/** 学习通请求重试策略：限流、退避与安全方法判断。 */

export function parseRetryAfter(value: string | null | undefined, now = Date.now()): number | undefined {
  if (!value) return undefined;
  const text = String(value).trim();
  if (/^\d+(?:\.\d+)?$/.test(text)) return Math.max(0, Math.min(60_000, Number(text) * 1000));
  const at = Date.parse(text);
  if (!Number.isFinite(at)) return undefined;
  return Math.max(0, Math.min(60_000, at - now));
}

export function retryDelayMs(
  attempt: number,
  opts: { status?: number; retryAfterMs?: number; random?: () => number } = {},
): number {
  if (opts.retryAfterMs !== undefined) return Math.max(0, Math.min(60_000, Math.round(opts.retryAfterMs)));
  const exponent = Math.max(0, Math.trunc(attempt) - 1);
  const base = Math.min(15_000, 500 * 2 ** exponent);
  const weighted = opts.status === 429 ? base * 2 : base;
  const random = (opts.random || Math.random)();
  return Math.min(15_000, Math.max(0, Math.round(weighted * (0.75 + random * 0.5))));
}

/** 只允许安全/显式声明可重试的请求自动重试；POST 提交默认最多尝试一次。 */
export function isRetryableMethod(method: string | undefined, explicit?: boolean): boolean {
  if (explicit !== undefined) return explicit;
  const value = (method || 'GET').toUpperCase();
  return value === 'GET' || value === 'HEAD';
}
