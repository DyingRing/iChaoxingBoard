import { Router } from 'express';
import { all } from '../../db.ts';
import { syncAll, getSyncStatus } from '../../services/sync.ts';
import { route } from '../shared.ts';

export const syncRouter = Router();
const router = syncRouter;

router.post('/sync', route(async (req, res) => {
  if (req.query.wait === '1') {
    const summary = await syncAll('manual');
    return res.json(summary);
  }
  void syncAll('manual').catch((e) => console.error('[sync]', e));
  res.status(202).json({ started: true });
}));

router.get('/sync/status', (_req, res) => {
  const status = getSyncStatus();
  const runs = all('SELECT * FROM sync_runs ORDER BY id DESC LIMIT 12').map((r: any) => ({
    ...r, stats: (() => { try { return JSON.parse(r.stats || '{}'); } catch { return {}; } })(),
  }));
  res.json({ ...status, runs });
});
