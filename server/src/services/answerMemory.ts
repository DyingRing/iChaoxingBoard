import { get, run } from '../db.ts';

/** 仅保存平台回看/人工明确确认过的正确答案；AI 未经验证的猜测不得写入。 */

export function normalizeQuestionStem(stem: string): string {
  return String(stem || '')
    .replace(/\s+/g, '')
    .replace(/[（(]\s*(单选题|多选题|判断题|填空题|简答题|阅读理解题?)\s*[）)]/g, '')
    .replace(/[［\[（(]\s*[A-Za-z0-9.、,，\s-]{1,12}\s*[分]?\s*[］\]）)]/g, '')
    .trim()
    .toLowerCase();
}

export function questionMemoryKey(stem: string, type: string): string {
  return `${String(type || 'unknown')}:${normalizeQuestionStem(stem)}`;
}

export interface ConfirmedAnswer { answer: string; source: string; updatedAt: string }

export function lookupConfirmedAnswer(stem: string, type: string): ConfirmedAnswer | null {
  const key = questionMemoryKey(stem, type);
  if (!normalizeQuestionStem(stem)) return null;
  const row = get<any>('SELECT answer, source, updated_at FROM answer_memory WHERE question_key = ?', key);
  if (!row || !row.answer) return null;
  run('UPDATE answer_memory SET hit_count = hit_count + 1, updated_at = ? WHERE question_key = ?', new Date().toISOString(), key);
  return { answer: String(row.answer), source: String(row.source || 'verified'), updatedAt: String(row.updated_at || '') };
}

/** source 只接受 platform/manual/verified，其他值拒绝，防止 AI 草稿污染答案记忆。 */
export function rememberConfirmedAnswer(stem: string, type: string, answer: string, source = 'verified'): boolean {
  const normalized = normalizeQuestionStem(stem);
  const cleanAnswer = String(answer || '').trim();
  if (!normalized || !cleanAnswer) return false;
  if (!['platform', 'manual', 'verified'].includes(source)) return false;
  const now = new Date().toISOString();
  run(`INSERT INTO answer_memory(question_key, stem, qtype, answer, source, hit_count, created_at, updated_at)
       VALUES (?, ?, ?, ?, ?, 0, ?, ?)
       ON CONFLICT(question_key) DO UPDATE SET stem = excluded.stem, qtype = excluded.qtype,
         answer = excluded.answer, source = excluded.source, updated_at = excluded.updated_at`,
    questionMemoryKey(stem, type), stem, String(type || ''), cleanAnswer, source, now, now);
  return true;
}

export function forgetAnswerMemory(stem: string, type: string): void {
  run('DELETE FROM answer_memory WHERE question_key = ?', questionMemoryKey(stem, type));
}
