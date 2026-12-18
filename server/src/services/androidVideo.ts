import crypto from 'node:crypto';

/**
 * Android 端视频真实播放桥。
 *
 * 安卓壳没有桌面 Edge/Chrome，无法由 Node 直接启动浏览器。这里把播放任务挂到内存队列，
 * 由 Android 常驻服务 `NodeService` 轮询取走，在服务内的隐藏 WebView 中注入 Cookie 打开
 * 学习通章节页，触发页面自带播放器真实播放（播放器原生上报进度），再把进度/结果回传。
 * 全程无悬浮窗、无需额外权限。
 */

export interface AndroidVideoOptions {
  cookies: Record<string, string>;
  course: { sourceId: string; classId: string; cpi: string };
  knowledgeId: string;
  objectId: string;
  title?: string;
  /** 播放倍速（默认 1，真实播放）。 */
  speed?: number;
  onProgress?: (percent: number, info: { currentTime: number; duration: number }) => void;
  onLog?: (line: string) => void;
}

export interface AndroidVideoResult {
  passed: boolean;
  duration: number;
  playedTo: number;
  message: string;
  cancelled?: boolean;
}

export interface AndroidVideoConfig {
  id: string;
  title: string;
  objectId: string;
  knowledgeId: string;
  speed: number;
  cookies: Record<string, string>;
  course: { sourceId: string; classId: string; cpi: string };
}

interface RequestState extends AndroidVideoConfig {
  createdAt: number;
  claimedAt: number | null;
  onProgress?: AndroidVideoOptions['onProgress'];
  onLog?: AndroidVideoOptions['onLog'];
  resolve: (result: AndroidVideoResult) => void;
  nudge: NodeJS.Timeout | null;
}

const requests = new Map<string, RequestState>();

/** 当前是否运行在 Android 壳的内嵌 Node 中。 */
export function isAndroidShell(): boolean {
  return process.platform === 'android' || process.env.STUDY_ANDROID_SHELL === '1';
}

/** 安卓端发起一个视频播放请求，等待应用内 WebView 接管并回传结果。 */
export function playVideoOnAndroid(opts: AndroidVideoOptions): Promise<AndroidVideoResult> {
  const id = crypto.randomUUID();
  const speed = Math.max(0.5, Math.min(4, opts.speed && Number.isFinite(opts.speed) ? opts.speed : 1));
  const log = (line: string) => opts.onLog?.(line);
  return new Promise<AndroidVideoResult>((resolve) => {
    const state: RequestState = {
      id,
      title: opts.title || '视频任务',
      objectId: opts.objectId,
      knowledgeId: opts.knowledgeId,
      speed,
      cookies: { ...opts.cookies },
      course: { ...opts.course },
      createdAt: Date.now(),
      claimedAt: null,
      onProgress: opts.onProgress,
      onLog: opts.onLog,
      resolve,
      nudge: null,
    };
    requests.set(id, state);
    log('已创建安卓播放请求，等待应用端接管挂课');
    let nudges = 0;
    state.nudge = setInterval(() => {
      if (!requests.has(id)) return;
      nudges++;
      if (!state.claimedAt) {
        log(nudges <= 3
          ? '等待安卓端接管播放（将在后台静默开始，无需悬浮窗）'
          : '仍在等待安卓端接管播放；请保持课序应用在前台或后台运行');
      } else if (nudges % 4 === 0) {
        log('安卓端正在后台播放视频，等待播放完成');
      }
    }, 15000);
  });
}

/** 安卓端轮询：返回最早一个尚未完成（未播放或正在播放）的请求摘要。 */
export function listPendingAndroidVideo(): { id: string; title: string; objectId: string; knowledgeId: string; createdAt: number; claimed: boolean } | null {
  let picked: RequestState | null = null;
  for (const state of requests.values()) {
    if (!picked || state.createdAt < picked.createdAt) picked = state;
  }
  if (!picked) return null;
  return {
    id: picked.id,
    title: picked.title,
    objectId: picked.objectId,
    knowledgeId: picked.knowledgeId,
    createdAt: picked.createdAt,
    claimed: picked.claimedAt !== null,
  };
}

/** 安卓端取走完整播放配置（含 Cookie）。 */
export function getAndroidVideoConfig(id: string): AndroidVideoConfig | null {
  const state = requests.get(id);
  if (!state) return null;
  if (state.claimedAt === null) state.claimedAt = Date.now();
  return {
    id: state.id,
    title: state.title,
    objectId: state.objectId,
    knowledgeId: state.knowledgeId,
    speed: state.speed,
    cookies: { ...state.cookies },
    course: { ...state.course },
  };
}

/** 安卓端上报播放进度（也可附带一条日志，用于向任务日志反馈自动恢复过程）。 */
export function updateAndroidVideoProgress(id: string, body: { percent?: number; currentTime?: number; duration?: number; log?: string }): boolean {
  const state = requests.get(id);
  if (!state) return false;
  const log = typeof body.log === 'string' ? body.log.trim() : '';
  if (log) state.onLog?.(log.slice(0, 180));
  const percent = Number(body.percent);
  const currentTime = Number(body.currentTime) || 0;
  const duration = Number(body.duration) || 0;
  if (Number.isFinite(percent)) {
    state.onProgress?.(Math.max(0, Math.min(100, percent)), { currentTime, duration });
  }
  return true;
}

/** 安卓端回报最终结果，解除 processVideo 的等待。 */
export function finishAndroidVideo(id: string, body: { passed?: boolean; message?: string; playedTo?: number; duration?: number; cancelled?: boolean }): boolean {
  const state = requests.get(id);
  if (!state) return false;
  requests.delete(id);
  if (state.nudge) clearInterval(state.nudge);
  const result: AndroidVideoResult = {
    passed: Boolean(body.passed),
    duration: Math.max(0, Number(body.duration) || 0),
    playedTo: Math.max(0, Number(body.playedTo) || 0),
    message: String(body.message || (body.passed ? '应用内浏览器真实播放已通过' : '应用内浏览器播放未通过')).slice(0, 300),
    cancelled: Boolean(body.cancelled),
  };
  state.resolve(result);
  return true;
}

/** 仅测试使用：清空挂起请求（不触发 resolve）。 */
export function resetAndroidVideoRequestsForTest(): void {
  for (const state of requests.values()) {
    if (state.nudge) clearInterval(state.nudge);
  }
  requests.clear();
}
