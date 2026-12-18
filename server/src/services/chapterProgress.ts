/** 章节任务点执行结果的汇总与重试建议。 */

export type ChapterPointOutcome = 'done' | 'awaiting' | 'manual' | 'failed';

export interface ChapterPointResult {
  /** 任务点标识，例如 `work-123`、`video`、`document:read`。 */
  key: string;
  /** 便于阅读的标签，例如 `video · 第 3 节`。 */
  label: string;
  outcome: ChapterPointOutcome;
  message?: string;
}

export interface ChapterSummary {
  total: number;
  done: number;
  awaiting: number;
  manual: number;
  failed: number;
  /** 只有 failed 的任务点值得自动重试；manual/awaiting 需要人处理。 */
  retryable: ChapterPointResult[];
  /** 需要人工介入的任务点。 */
  blocked: ChapterPointResult[];
}

export function summarizeChapterPoints(results: ChapterPointResult[]): ChapterSummary {
  const summary: ChapterSummary = { total: results.length, done: 0, awaiting: 0, manual: 0, failed: 0, retryable: [], blocked: [] };
  for (const item of results) {
    if (item.outcome === 'done') summary.done++;
    else if (item.outcome === 'awaiting') { summary.awaiting++; summary.blocked.push(item); }
    else if (item.outcome === 'manual') { summary.manual++; summary.blocked.push(item); }
    else { summary.failed++; summary.retryable.push(item); }
  }
  return summary;
}

/** 章节整体结论：全部完成 / 等待提交 / 需要人工 / 可自动重试。 */
export function chapterOutcome(summary: ChapterSummary): 'done' | 'awaiting' | 'manual' | 'retryable' {
  if (summary.total === 0) return 'manual';
  if (summary.awaiting > 0 && summary.manual === 0 && summary.failed === 0) return 'awaiting';
  if (summary.manual > 0) return 'manual';
  if (summary.failed > 0) return 'retryable';
  return 'done';
}

/** 给用户的单行说明，避免把失败与人工混为一谈。 */
export function describeChapterSummary(summary: ChapterSummary): string {
  const outcome = chapterOutcome(summary);
  if (outcome === 'done') return `全部 ${summary.total} 个任务点已完成`;
  if (outcome === 'awaiting') return `答案已保存为草稿，等待手动提交：${summary.blocked.map((item) => item.label).join('；')}`;
  if (outcome === 'manual') {
    const manual = summary.blocked.map((item) => `${item.label}${item.message ? `（${item.message}）` : ''}`).join('；');
    return summary.failed > 0
      ? `仍需人工：${manual}；另有 ${summary.failed} 个任务点失败可重试`
      : `仍需人工：${manual}`;
  }
  return `${summary.failed} 个任务点失败可重试：${summary.retryable.map((item) => item.label).join('；')}`;
}

export interface ChapterPointJob {
  key: string;
  label: string;
}

export interface ChapterPointPlan extends ChapterPointJob {
  /** true 表示上次已成功，本次可跳过。 */
  skip: boolean;
}

/**
 * 断点续跑计划：
 * - 章节已被学习通标记完成 → 全部跳过。
 * - 否则只跳过上次记录为 done 的任务点。
 * - 如果按记录会全部跳过、但章节仍未完成，说明记录已过期 → 全部重跑，避免“假完成”。
 */
export function planChapterPoints(
  jobs: ChapterPointJob[],
  previous: Record<string, string | undefined>,
  chapterCompleted: boolean,
): ChapterPointPlan[] {
  if (chapterCompleted) return jobs.map((job) => ({ ...job, skip: true }));
  const plan = jobs.map((job) => ({ ...job, skip: previous[job.key] === 'done' }));
  if (plan.length > 0 && plan.every((item) => item.skip)) return jobs.map((job) => ({ ...job, skip: false }));
  return plan;
}
