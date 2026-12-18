/** 视频任务的轻量并发与全局限速工具。 */

export class VideoRateLimiter {
  private nextAt = 0;
  constructor(private readonly minIntervalMs: number) {}

  async wait(): Promise<void> {
    const now = Date.now();
    const waitMs = Math.max(0, this.nextAt - now);
    this.nextAt = Math.max(now, this.nextAt) + this.minIntervalMs;
    if (waitMs > 0) await new Promise((resolve) => setTimeout(resolve, waitMs));
  }
}

let sharedLimiter: VideoRateLimiter | null = null;
let sharedInterval = -1;

/** 全局限速：同一 Node 进程里所有视频上报共用，而不是每个 worker 各自限速。 */
export function getVideoRateLimiter(): VideoRateLimiter {
  const interval = Math.max(250, Number(process.env.STUDY_VIDEO_REPORT_INTERVAL_MS) || 2000);
  if (!sharedLimiter || sharedInterval !== interval) {
    sharedLimiter = new VideoRateLimiter(interval);
    sharedInterval = interval;
  }
  return sharedLimiter;
}

export function getVideoConcurrency(): number {
  const fromEnv = Number(process.env.STUDY_VIDEO_CONCURRENCY);
  if (Number.isFinite(fromEnv) && fromEnv > 0) return Math.min(12, Math.floor(fromEnv));
  return process.platform === 'android' || process.env.STUDY_ANDROID_SHELL === '1' ? 1 : 3;
}

/** 按最大并发跑完一组任务，保持结果顺序；单个 worker 抛错由调用方处理。 */
export async function mapLimit<T, R>(items: T[], limit: number, worker: (item: T, index: number) => Promise<R>): Promise<R[]> {
  const size = Math.max(1, Math.min(items.length || 1, Math.floor(limit) || 1));
  const results = new Array<R>(items.length);
  let next = 0;
  const runners = Array.from({ length: Math.min(size, items.length) }, async () => {
    for (;;) {
      const index = next++;
      if (index >= items.length) return;
      results[index] = await worker(items[index], index);
    }
  });
  await Promise.all(runners);
  return results;
}
