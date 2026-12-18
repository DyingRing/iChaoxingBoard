import { Router } from 'express';
import { all, getSetting } from '../../db.ts';

export const timetableRouter = Router();
const router = timetableRouter;

router.get('/timetable', (_req, res) => {
  const lessons = all<any>('SELECT * FROM timetable ORDER BY day_of_week, start_time').map((l) => ({
    ...l, weeks: (() => { try { return JSON.parse(l.weeks || '[]'); } catch { return []; } })(),
  }));
  res.json({ lessons, meta: getSetting('timetableMeta', null) });
});
