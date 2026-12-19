import type { ChaoxingClient } from '../chaoxing/client.ts';
import type { AiQuestion, AiQuestionType } from './ai/types.ts';
import { answerQuestionDetailed } from './ai/answer.ts';
import type { AiTraceContext } from './ai/trace.ts';
import type { VideoQuiz } from './videoPageRuntime.ts';

function quizType(quiz: VideoQuiz): AiQuestionType {
  if (quiz.multiple) return 'multiple';
  if (quiz.options.length === 2 && quiz.options.every((opt) => /对|错|正确|错误|true|false|√|×/i.test(opt))) return 'judgement';
  return 'single';
}

/** 视频中途弹题走现有 AI 通道；失败/无答案返回 null，由调用方转人工，不盲选。 */
export async function answerVideoQuiz(
  quiz: VideoQuiz,
  client?: ChaoxingClient,
  traceCtx?: AiTraceContext,
): Promise<string | null> {
  if (!quiz.options.length) return null;
  const type = quizType(quiz);
  const question: AiQuestion = {
    id: 'video-quiz',
    type,
    title: quiz.stem || '视频播放中的弹题',
    options: quiz.options,
  };
  const allowed = type === 'judgement' ? ['true', 'false'] : quiz.options.map((_, index) => String.fromCharCode(65 + index));
  try {
    const detailed = await answerQuestionDetailed(question, client, traceCtx, allowed);
    return detailed.answer || null;
  } catch {
    return null;
  }
}
