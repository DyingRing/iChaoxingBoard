import { Router } from 'express';
import { all, get, setSetting, getSetting } from '../../db.ts';
import { buildAutoPlan, getAvailability, getPlannerSummary, defaultAvailability } from '../../services/planner.ts';
import { nowIso } from '../../time.ts';
import type { TaskRow } from '../../types.ts';
import { decorateTask } from '../shared.ts';

export const plannerRouter = Router();
const router = plannerRouter;

router.get('/planner', (_req, res) => {
  const avail = getAvailability();
  const meta = getSetting<any>('plannerMeta', {});
  const from = nowIso();
  const to = new Date(Date.now() + avail.horizonDays * 86_400_000).toISOString();
  const blocks = all<any>(`SELECT b.*, t.title AS task_title, t.course_name, t.kind AS task_kind
    FROM time_blocks b LEFT JOIN tasks t ON t.id = b.task_id
    WHERE b.start_at < ? AND b.end_at > ? AND b.status != 'cancelled' ORDER BY b.start_at`, to, from);
  const unscheduled = all<TaskRow>(`SELECT t.* FROM tasks t
    JOIN courses c ON c.id = t.course_id AND c.hidden = 0 AND c.auto_plan_enabled = 1
    WHERE t.active = 1 AND t.completed = 0 AND t.ignored = 0 AND t.id NOT IN
    (SELECT DISTINCT task_id FROM time_blocks WHERE task_id IS NOT NULL AND status != 'cancelled')
    ORDER BY (t.deadline IS NULL), t.deadline ASC`).map(decorateTask);
  const enabledCourses = get<{ n: number }>('SELECT COUNT(*) AS n FROM courses WHERE hidden = 0 AND auto_plan_enabled = 1')?.n || 0;
  const totalCourses = get<{ n: number }>('SELECT COUNT(*) AS n FROM courses WHERE hidden = 0')?.n || 0;
  res.json({ settings: avail, meta, blocks, unscheduled, autoPlanEnabled: getSetting('autoPlanEnabled', true), enabledCourses, totalCourses });
});

router.put('/planner/settings', (req, res) => {
  const current = getAvailability(); const body = req.body || {};
  const next: any = { ...current };
  for (const key of ['horizonDays', 'maxDailyStudyMinutes', 'blockMinutes', 'shortBlockMinutes', 'breakMinutes', 'autoPlanEnabled'] as const) {
    if (key in body) next[key] = typeof current[key] === 'boolean' ? Boolean(body[key]) : Number(body[key]);
  }
  if (Number.isFinite(next.horizonDays)) next.horizonDays = Math.max(1, Math.min(45, next.horizonDays));
  if (Number.isFinite(next.maxDailyStudyMinutes)) next.maxDailyStudyMinutes = Math.max(30, Math.min(720, next.maxDailyStudyMinutes));
  if (Number.isFinite(next.blockMinutes)) next.blockMinutes = Math.max(20, Math.min(120, next.blockMinutes));
  if (Number.isFinite(next.breakMinutes)) next.breakMinutes = Math.max(0, Math.min(30, next.breakMinutes));
  if (body.days && typeof body.days === 'object') {
    next.days = { ...current.days };
    for (const [dow, slots] of Object.entries(body.days)) {
      if (!/^[0-6]$/.test(dow) || !Array.isArray(slots)) continue;
      next.days[dow] = slots.map((s: any) => ({ start: String(s.start || '00:00').slice(0, 5), end: String(s.end || '00:00').slice(0, 5) }))
        .filter((s: any) => /^\d{2}:\d{2}$/.test(s.start) && /^\d{2}:\d{2}$/.test(s.end) && s.end > s.start);
    }
  }
  setSetting('availability', next);
  if ('autoPlanEnabled' in body) setSetting('autoPlanEnabled', Boolean(body.autoPlanEnabled));
  const result = getSetting<boolean>('autoPlanEnabled', true) ? buildAutoPlan({ trigger: '更新可用时间' }) : null;
  res.json({ settings: next, result });
});

router.post('/planner/run', (_req, res) => {
  res.json(buildAutoPlan({ trigger: '手动重排' }));
});
