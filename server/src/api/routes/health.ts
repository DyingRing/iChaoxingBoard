import { Router } from 'express';
import { APP_NAME, APP_VERSION } from '../../config.ts';
import { nowIso } from '../../time.ts';

export const healthRouter = Router();
const router = healthRouter;

router.get('/health', (_req, res) => {
  res.json({ ok: true, name: APP_NAME, version: APP_VERSION, time: nowIso(), timezone: 'Asia/Shanghai' });
});
