import { all, getSetting } from '../db.ts';
import { endOfLocalDayIso, localDateKey, startOfLocalDayIso } from '../time.ts';
import type { TaskRow } from '../types.ts';

export type Handler = (req: any, res: any, next: any) => unknown | Promise<unknown>;

export function route(fn: Handler) {
  return (req: any, res: any, next: any) => Promise.resolve(fn(req, res, next)).catch(next);
}

export function taskPriorityScore(task: TaskRow): number {
  const now = Date.now();
  if (task.deadline) {
    const diff = new Date(task.deadline).getTime() - now;
    if (diff < 0) return 1000 + Math.min(500, Math.abs(diff) / 3_600_000);
    if (diff <= 3 * 3_600_000) return 900;
    if (diff <= 12 * 3_600_000) return 820;
    if (diff <= 24 * 3_600_000) return 760;
    if (diff <= 72 * 3_600_000) return 640;
    return 500 - Math.min(300, diff / 86_400_000);
  }
  const weights: Record<string, number> = { exam: 130, homework: 110, activity: 90, live: 80, chapter: 60, discussion: 35, notice: 20, todo: 50 };
  return (weights[task.kind] || 40) + (task.pinned ? 80 : 0);
}

export function decorateTask(task: TaskRow): any {
  const now = Date.now();
  const due = task.deadline ? new Date(task.deadline).getTime() : null;
  return {
    ...task,
    completed: Boolean(task.completed), active: Boolean(task.active), ignored: Boolean(task.ignored), pinned: Boolean(task.pinned),
    overdue: Boolean(due != null && due < now && !task.completed),
    dueSoon: Boolean(due != null && due >= now && due - now <= 24 * 3_600_000),
    dueWithin72h: Boolean(due != null && due >= now && due - now <= 72 * 3_600_000),
    priorityScore: taskPriorityScore(task),
  };
}

export function listTasks(query: any): TaskRow[] {
  const clauses = ["source IN ('chaoxing','manual')"];
  const params: any[] = [];
  const status = String(query.status || 'active');
  if (status === 'active') clauses.push('active = 1 AND completed = 0 AND ignored = 0');
  else if (status === 'inbox') clauses.push('active = 1 AND completed = 0');
  else if (status === 'ignored') clauses.push('ignored = 1');
  else if (status === 'completed') clauses.push('completed = 1');
  if (query.kind) {
    const kinds = String(query.kind).split(',').filter(Boolean);
    if (kinds.length) { clauses.push(`kind IN (${kinds.map(() => '?').join(',')})`); params.push(...kinds); }
  }
  if (query.courseId) { clauses.push('course_id = ?'); params.push(query.courseId); }
  if (query.date) {
    clauses.push('((deadline >= ? AND deadline <= ?) OR (start_at >= ? AND start_at <= ?))');
    params.push(startOfLocalDayIso(String(query.date)), endOfLocalDayIso(String(query.date)), startOfLocalDayIso(String(query.date)), endOfLocalDayIso(String(query.date)));
  }
  if (query.q) {
    clauses.push('(title LIKE ? OR course_name LIKE ? OR description LIKE ?)');
    const q = `%${String(query.q)}%`;
    params.push(q, q, q);
  }
  const limit = Math.min(2000, Math.max(1, Number(query.limit) || 500));
  return all<TaskRow>(`SELECT * FROM tasks WHERE ${clauses.join(' AND ')} ORDER BY (deadline IS NULL) ASC, deadline ASC, priority DESC, id ASC LIMIT ${limit}`, ...params);
}

export function parseJsonSetting<T>(key: string, fallback: T): T {
  return getSetting<T>(key, fallback);
}

export function dueOnDateKey(iso: string | null, dateKey: string): boolean {
  return Boolean(iso && localDateKey(new Date(iso)) === dateKey);
}
