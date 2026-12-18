import test from 'node:test';
import assert from 'node:assert/strict';
import { buildAgenda } from '../services/agenda.ts';

function task(id: string, patch: Record<string, any> = {}): any {
  return {
    id, source: 'chaoxing', source_id: id, kind: 'homework', course_id: 'c1', course_name: '演示课程',
    title: id, description: '', status: '未交', score: null, deadline: null, start_at: null,
    completed: 0, completed_at: null, completion_source: 'source', active: 1, ignored: 0, pinned: 0, priority: 0,
    estimated_minutes: 45, url: '', detail_url: '', parent_id: null, raw: '{}',
    first_seen_at: '', last_seen_at: '', synced_at: '', ...patch,
  };
}

test('待办日程聚合：按北京时间分逾期/今天/未来 N 天/无截止并过滤结束项', () => {
  const now = new Date('2026-12-18T02:00:00.000Z'); // 北京时间 12-18 10:00
  const rows = [
    task('overdue', { deadline: '2026-12-18T01:00:00.000Z' }), // 09:00 已逾期
    task('today', { deadline: '2026-12-18T10:00:00.000Z', priority: 2 }), // 18:00 今天
    task('upcoming', { kind: 'exam', deadline: '2026-12-21T02:00:00.000Z' }),
    task('later', { deadline: '2027-01-10T02:00:00.000Z' }), // 超出 7 天
    task('unscheduled'),
    task('done', { completed: 1, deadline: '2026-12-18T01:00:00.000Z' }),
    task('ignored', { ignored: 1, deadline: '2026-12-18T01:00:00.000Z' }),
  ];
  const agenda = buildAgenda(rows, now, 7);
  assert.deepEqual(agenda.counts, { overdue: 1, today: 1, upcoming: 1, unscheduled: 1, total: 4 });
  assert.equal(agenda.overdue[0].id, 'overdue');
  assert.equal(agenda.today[0].id, 'today');
  assert.equal(agenda.upcoming[0].id, 'upcoming');
  assert.equal(agenda.unscheduled[0].id, 'unscheduled');
  assert.equal(agenda.generatedAt, now.toISOString());
  assert.equal(agenda.horizonDays, 7);
});
