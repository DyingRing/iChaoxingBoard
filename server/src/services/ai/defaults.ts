import type { AiConfig } from './types.ts';

/** AI 请求的默认参数。具体任务可通过设置覆盖，避免在调用点散落魔法数字。 */
export const DEFAULT_AI_MODEL = 'deepseek-chat';
export const DEFAULT_AI_TEMPERATURE = 0.1;
export const DEFAULT_AI_TIMEOUT_MS = 120_000;
export const MIN_AI_TIMEOUT_MS = 5_000;
export const MAX_AI_TIMEOUT_MS = 600_000;

export function clampTemperature(value: unknown, fallback = DEFAULT_AI_TEMPERATURE): number {
  const n = Number(value);
  if (!Number.isFinite(n)) return fallback;
  return Math.max(0, Math.min(2, n));
}

export function resolveAiTimeoutMs(value: unknown, fallback = DEFAULT_AI_TIMEOUT_MS): number {
  const n = Number(value);
  if (!Number.isFinite(n) || n <= 0) return fallback;
  return Math.max(MIN_AI_TIMEOUT_MS, Math.min(MAX_AI_TIMEOUT_MS, Math.floor(n)));
}

export function resolveMainModel(cfg: AiConfig): string {
  return String(cfg.model || '').trim() || DEFAULT_AI_MODEL;
}

/** 草稿检查的三个角色模型：未单独配置时逐级回退到主模型/复核模型，不硬编码供应商模型名。 */
export function resolveReviewModels(cfg: AiConfig): {
  transcribe: string;
  verify: string;
  arbitrate: string;
} {
  const main = resolveMainModel(cfg);
  const transcribe = String(cfg.reviewTranscribeModel || '').trim() || main;
  const verify = String(cfg.reviewVerifyModel || '').trim() || main;
  const arbitrate = String(cfg.reviewArbitrateModel || '').trim() || verify;
  return { transcribe, verify, arbitrate };
}
