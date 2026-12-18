import type { TaskRow } from '../types.ts';
import { localDateKey } from '../time.ts';

export interface AgendaSummary {
  generatedAt: string;
  horizonDays: number;
  counts: { overdue: number; today: number; upcoming: number; unscheduled: number; total: number };
  overdue: TaskRow[];
  today: TaskRow[];
  upcoming: TaskRow[];
  unscheduled: TaskRow[];
}

function byDeadline(a: TaskRow, b: TaskRow): number {
  const at = a.deadline ? new Date(a.deadline).getTime() : Number.POSITIVE_INFINITY;
  const bt = b.deadline ? new Date(b.deadline).getTime() : Number.POSITIVE_INFINITY;
  if (at !== bt) return at - bt;
  return (b.priority || 0) - (a.priority || 0) || a.id.localeCompare(b.id);
}

/**
 * 按北京时间整理当前仍有效的学习通任务：
 * 逾期 / 今天截止 / 未来 horizonDays 天内截止 / 无截止时间（灵活安排）。
 */
export function buildAgenda(tasks: TaskRow[], now = new Date(), horizonDays = 7): AgendaSummary {
  const days = Math.max(1, Math.min(30, Math.trunc(Number(horizonDays) || 7)));
  const nowMs = now.getTime();
  const todayKey = localDateKey(now);
  const horizonMs = nowMs + days * 86_400_000;
  const result: AgendaSummary = {
    generatedAt: now.toISOString(), horizonDays: days,
    counts: { overdue: 0, today: 0, upcoming: 0, unscheduled: 0, total: 0 },
    overdue: [], today: [], upcoming: [], unscheduled: [],
  };
  for (const task of tasks) {
    if (!task.active || task.completed || task.ignored) continue;
    if (!task.deadline) { result.unscheduled.push(task); continue; }
    const deadline = new Date(task.deadline).getTime();
    if (!Number.isFinite(deadline)) { result.unscheduled.push(task); continue; }
    if (deadline < nowMs) result.overdue.push(task);
    else if (localDateKey(new Date(deadline)) === todayKey) result.today.push(task);
    else if (deadline <= horizonMs) result.upcoming.push(task);
    else continue;
  }
  for (const key of ['overdue', 'today', 'upcoming', 'unscheduled'] as const) {
    result[key].sort(byDeadline);
    result.counts[key] = result[key].length;
    result.counts.total += result[key].length;
  }
  return result;
}
