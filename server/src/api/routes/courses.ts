import { Router } from 'express';
import { all, get, run, getSetting, logActivity } from '../../db.ts';
import { buildAutoPlan } from '../../services/planner.ts';
import type { CourseRow, TaskRow } from '../../types.ts';
import { decorateTask } from '../shared.ts';

export const coursesRouter = Router();
const router = coursesRouter;

router.get('/courses', (_req, res) => {
  const courses = all<any>(`
    SELECT c.*,
      (SELECT COUNT(*) FROM tasks t WHERE t.course_id = c.id AND t.active = 1 AND t.completed = 0 AND t.ignored = 0) AS pending_count,
      (SELECT COUNT(*) FROM tasks t WHERE t.course_id = c.id AND t.completed = 1) AS completed_count,
      (SELECT MIN(t.deadline) FROM tasks t WHERE t.course_id = c.id AND t.active = 1 AND t.completed = 0 AND t.ignored = 0 AND t.deadline IS NOT NULL) AS next_deadline
    FROM courses c WHERE c.hidden = 0 ORDER BY pending_count DESC, c.name ASC
  `);
  res.json({ courses });
});

router.get('/courses/:id', (req, res) => {
  const course = get<CourseRow>('SELECT * FROM courses WHERE id = ?', req.params.id);
  if (!course) return res.status(404).json({ error: '课程不存在' });
  const tasks = all<TaskRow>('SELECT * FROM tasks WHERE course_id = ? ORDER BY active DESC, (deadline IS NULL), deadline ASC', course.id).map(decorateTask);
  const timetable = all<any>('SELECT * FROM timetable WHERE course_name = ? ORDER BY day_of_week, start_time', course.name);
  res.json({ course, tasks, timetable });
});

router.patch('/courses/:id', (req, res) => {
  const course = get<CourseRow>('SELECT * FROM courses WHERE id = ?', req.params.id);
  if (!course) return res.status(404).json({ error: '课程不存在' });
  const enabled = Boolean(req.body?.autoPlanEnabled);
  run('UPDATE courses SET auto_plan_enabled = ? WHERE id = ?', enabled ? 1 : 0, course.id);
  const result = getSetting<boolean>('autoPlanEnabled', true)
    ? buildAutoPlan({ trigger: enabled ? '开启课程自动排程' : '关闭课程自动排程' })
    : null;
  logActivity('planner', `${enabled ? '开启' : '关闭'}《${course.name}》的自动排程`);
  res.json({ course: get<CourseRow>('SELECT * FROM courses WHERE id = ?', course.id), result });
});
