import crypto from 'node:crypto';
import type { ChaoxingClient } from '../../chaoxing/client.ts';
import { get, run } from '../../db.ts';
import { nowIso } from '../../time.ts';
import { ManualRequired } from '../errors.ts';
import type { AiQuestion } from './types.ts';
import type { AiTraceContext } from './trace.ts';
import { askAi } from './ask.ts';
import { insertAiTrace, resolveAiTraceContext } from './trace.ts';
import { normalizeAnswer } from './answer.ts';
import { vault } from '../../vault.ts';
import type { AiConfig } from './types.ts';
import { resolveReviewModels } from './defaults.ts';

function transcriptionFingerprint(question: AiQuestion, model: string): string {
  return crypto.createHash('sha256').update(JSON.stringify({
    type: question.type, title: question.title, options: question.options, images: question.images || [], model,
  })).digest('hex');
}

/**
 * 手动检查答案（兼容旧函数名 reviewDraftWithPro）：
 * 1. 图片题先用配置的转写模型读图转录为 LaTeX 文本，并按 task/question/图片指纹缓存，后续复用；
 * 2. 用配置的复核模型盲答（不传草稿答案），程序比较独立结果与草稿；
 * 3. 只有不一致的题才第二次调用配置的裁决模型进行裁决修改。
 * 注意：ai_transcriptions 只缓存“图片转题目文字”，不缓存答案；每次检查都会重新调用复核模型，
 * 不会从 ai_traces 或历史检查结果里取答案复用。
 * 模型优先级：单独的 review*Model 配置 > 主模型 > DEFAULT_AI_MODEL，不在调用点硬编码供应商模型名。
 */
export async function reviewDraftWithPro(
  questions: AiQuestion[],
  client: ChaoxingClient | undefined,
  traceCtx?: AiTraceContext,
): Promise<Record<string, string>> {
  const cfg = vault.get<AiConfig>('ai', {});
  const { transcribe: transcribeModel, verify: verifyModel, arbitrate: arbitrateModel } = resolveReviewModels(cfg);
  const trace = resolveAiTraceContext(traceCtx);
  const traceTaskId = trace.taskId;
  const traceTaskTitle = trace.taskTitle;
  const cacheScope = traceTaskId || (traceCtx?.jobId ? `job:${traceCtx.jobId}` : null);
  const result: Record<string, string> = {};

  for (const question of questions) {
    let proQuestion: AiQuestion = question;
    if (question.images?.length) {
      const questionCacheId = question.traceId || question.id;
      const fingerprint = transcriptionFingerprint(question, transcribeModel);
      const cached = cacheScope
        ? get<{ transcription: string; model?: string }>(
          'SELECT transcription, model FROM ai_transcriptions WHERE task_id = ? AND question_id = ? AND image_fingerprint = ?',
          cacheScope, questionCacheId, fingerprint)
        : undefined;
      let transcription = cached?.transcription?.trim() || '';
      if (transcription) {
        insertAiTrace({
          job_id: traceCtx?.jobId ?? null, task_id: traceTaskId, task_title: traceTaskTitle, mode: 'transcribe_cache',
          question_index: question.index ?? null, question_id: questionCacheId, question_type: question.type,
          question_title: question.title, options_json: JSON.stringify(question.options),
          images_json: JSON.stringify((question.images || []).map((url) => ({ url, file: '' }))),
          draft_answer: null, answer: transcription, raw_answer: transcription, model: 'cache',
          reasoning: '', content: transcription, request_json: JSON.stringify({ cached: true, fingerprint, images: question.images || [] }),
          response_json: JSON.stringify({ transcription }), usage_json: '{}', finish_reason: 'cache', error: null,
          created_at: nowIso(), duration_ms: 0,
        });
      } else {
        const transcribed = await askAi([{
          id: question.id, type: question.type, title: question.title, options: question.options,
          images: question.images, index: question.index, traceId: question.traceId,
        }], client, 'transcribe', { ...traceCtx, modelOverride: transcribeModel });
        transcription = String(transcribed[question.id] || '').trim();
        if (!transcription) throw new ManualRequired(`第 ${question.index ?? '?'} 题图片转录失败，无法交给复核模型检查`);
        if (cacheScope) {
          const now = nowIso();
          run(`INSERT INTO ai_transcriptions(task_id, question_id, image_fingerprint, transcription, model, created_at, updated_at)
            VALUES (?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT(task_id, question_id, image_fingerprint) DO UPDATE SET
              transcription = excluded.transcription, model = excluded.model, updated_at = excluded.updated_at`,
            cacheScope, questionCacheId, fingerprint, transcription, transcribeModel, now, now);
        }
      }
      const hasImageOptions = question.options.some((option) => option.includes('[图片选项]'));
      const options = hasImageOptions
        ? question.options.map((_, index) => `${String.fromCharCode(65 + index)}、选项内容见转录文本`)
        : question.options;
      proQuestion = {
        ...question,
        title: `【图片题转录】第 ${question.index ?? '?'} 题：${transcription}`,
        options,
        images: undefined,
      };
    }

    // 第一轮：复核模型盲答，不传入转写/草稿答案，避免锚定。
    const { draftAnswer: _draftAnswer, candidateAnswer: _candidateAnswer, ...blindQuestion } = proQuestion;
    const verified = await askAi([blindQuestion], client, 'verify', { ...traceCtx, modelOverride: verifyModel });
    const verifyRaw = String(verified[question.id] ?? '');
    const allowedValues = question.type === 'judgement' ? ['true', 'false'] : question.options.map((_, index) => String.fromCharCode(65 + index));
    const draftNorm = normalizeAnswer(question.draftAnswer || '', question.type, allowedValues);
    const verifyNorm = normalizeAnswer(verifyRaw, question.type, allowedValues);
    if (verifyNorm && verifyNorm === draftNorm) {
      result[question.id] = verifyRaw || question.draftAnswer || '';
      continue;
    }
    if (!draftNorm && verifyNorm) {
      result[question.id] = verifyRaw;
      continue;
    }
    // 第二轮：仅对结果不一致或复核模型未能给出有效答案的题，交给裁决模型结合两个候选裁决修改。
    const arbitrated = await askAi([{
      ...proQuestion,
      draftAnswer: question.draftAnswer ?? '',
      candidateAnswer: verifyRaw,
    }], client, 'arbitrate', { ...traceCtx, modelOverride: arbitrateModel });
    result[question.id] = String(arbitrated[question.id] ?? verifyRaw ?? question.draftAnswer ?? '');
  }
  return result;
}
