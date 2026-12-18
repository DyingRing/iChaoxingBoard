import { Router } from 'express';
import {
  finishAndroidVideo,
  getAndroidVideoConfig,
  listPendingAndroidVideo,
  updateAndroidVideoProgress,
} from '../../services/androidVideo.ts';

/** Android 壳专用的本机接口：轮询播放请求、取 Cookie 配置、回传进度与结果。 */
export const androidRouter = Router();

androidRouter.get('/android/video/pending', (_req, res) => {
  res.json({ request: listPendingAndroidVideo() });
});

androidRouter.get('/android/video/requests/:id', (req, res) => {
  const request = getAndroidVideoConfig(String(req.params.id));
  if (!request) return res.status(404).json({ error: '播放请求不存在或已结束' });
  res.json({ request });
});

androidRouter.post('/android/video/requests/:id/progress', (req, res) => {
  const ok = updateAndroidVideoProgress(String(req.params.id), req.body || {});
  if (!ok) return res.status(404).json({ error: '播放请求不存在或已结束' });
  res.json({ ok: true });
});

androidRouter.post('/android/video/requests/:id/result', (req, res) => {
  const ok = finishAndroidVideo(String(req.params.id), req.body || {});
  if (!ok) return res.status(404).json({ error: '播放请求不存在或已结束' });
  res.json({ ok: true });
});
