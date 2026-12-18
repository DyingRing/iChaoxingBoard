import { Router } from 'express';
import { all } from '../../db.ts';
import { buildAgenda } from '../../services/agenda.ts';
import type { TaskRow } from '../../types.ts';

export const agendaRouter = Router();
const router = agendaRouter;

router.get('/agenda', (req, res) => {
  const days = Number(req.query.days) || 7;
  const courseId = req.query.courseId ? String(req.query.courseId) : '';
  const rows = courseId
    ? all<TaskRow>("SELECT * FROM tasks WHERE source IN ('chaoxing','manual') AND active = 1 AND completed = 0 AND ignored = 0 AND course_id = ? ORDER BY (deadline IS NULL), deadline ASC", courseId)
    : all<TaskRow>("SELECT * FROM tasks WHERE source IN ('chaoxing','manual') AND active = 1 AND completed = 0 AND ignored = 0 ORDER BY (deadline IS NULL), deadline ASC");
  res.json(buildAgenda(rows, new Date(), days));
});
