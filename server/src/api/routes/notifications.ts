import { Router } from 'express';
import { all, get, run } from '../../db.ts';
import { nowIso } from '../../time.ts';
import { notifyInApp, sendOutbound } from '../../services/notifier.ts';
import { route } from '../shared.ts';

export const notificationsRouter = Router();
const router = notificationsRouter;

router.get('/notifications', (req, res) => {
  const limit = Math.min(200, Math.max(1, Number(req.query.limit) || 50));
  const notifications = all<any>('SELECT * FROM notifications ORDER BY id DESC LIMIT ?', limit);
  const unread = get<{ n: number }>('SELECT COUNT(*) AS n FROM notifications WHERE read_at IS NULL')?.n || 0;
  res.json({ notifications, unread });
});

router.post('/notifications/read', (req, res) => {
  if (req.body?.all) run('UPDATE notifications SET read_at = ? WHERE read_at IS NULL', nowIso());
  else if (Array.isArray(req.body?.ids)) for (const id of req.body.ids) run('UPDATE notifications SET read_at = ? WHERE id = ?', nowIso(), id);
  else if (req.body?.id) run('UPDATE notifications SET read_at = ? WHERE id = ?', nowIso(), req.body.id);
  res.json({ ok: true });
});

router.delete('/notifications/:id', (req, res) => { run('DELETE FROM notifications WHERE id = ?', req.params.id); res.json({ ok: true }); });

router.post('/notifications/test', route(async (_req, res) => {
  const results = await sendOutbound('这是一条测试提醒', '课序已连接到你的提醒通道。', { urgent: true });
  notifyInApp('info', '测试通知已发送', '如果浏览器通知已授权，这里也会弹出一条。', null, 'system');
  res.json({ ok: true, results });
}));

router.get('/activity', (_req, res) => {
  res.json({ items: all('SELECT * FROM activity_log ORDER BY id DESC LIMIT 30') });
});
