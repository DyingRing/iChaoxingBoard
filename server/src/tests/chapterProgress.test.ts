import test from 'node:test';
import assert from 'node:assert/strict';
import { chapterOutcome, describeChapterSummary, summarizeChapterPoints } from '../services/chapterProgress.ts';

test('章节结果汇总：区分完成、待提交、人工与可重试', () => {
  const summary = summarizeChapterPoints([
    { key: 'v1', label: 'video · 第 1 节', outcome: 'done' },
    { key: 'w1', label: 'work · 章节测验', outcome: 'awaiting', message: '草稿未提交' },
    { key: 'd1', label: 'document · 讲义', outcome: 'failed', message: 'HTTP 503' },
    { key: 'l1', label: 'live · 直播', outcome: 'manual', message: '需要人脸核验' },
  ]);
  assert.equal(summary.total, 4);
  assert.equal(summary.done, 1);
  assert.equal(summary.awaiting, 1);
  assert.equal(summary.failed, 1);
  assert.equal(summary.manual, 1);
  assert.deepEqual(summary.retryable.map((i) => i.key), ['d1']);
  assert.deepEqual(summary.blocked.map((i) => i.key), ['w1', 'l1']);
});

test('章节结论：人工优先于可重试，待提交单独成态', () => {
  assert.equal(chapterOutcome(summarizeChapterPoints([])), 'manual');
  assert.equal(chapterOutcome(summarizeChapterPoints([{ key: 'a', label: 'a', outcome: 'done' }])), 'done');
  assert.equal(chapterOutcome(summarizeChapterPoints([
    { key: 'a', label: 'a', outcome: 'awaiting' },
  ])), 'awaiting');
  assert.equal(chapterOutcome(summarizeChapterPoints([
    { key: 'a', label: 'a', outcome: 'failed' },
    { key: 'b', label: 'b', outcome: 'manual' },
  ])), 'manual');
  assert.equal(chapterOutcome(summarizeChapterPoints([
    { key: 'a', label: 'a', outcome: 'failed' },
  ])), 'retryable');
});

test('章节说明：失败可重试与人工分开描述', () => {
  const retryable = summarizeChapterPoints([{ key: 'd1', label: 'document · 讲义', outcome: 'failed' }]);
  assert.match(describeChapterSummary(retryable), /失败可重试/);

  const manual = summarizeChapterPoints([
    { key: 'l1', label: 'live · 直播', outcome: 'manual', message: '需要人脸核验' },
    { key: 'd1', label: 'document · 讲义', outcome: 'failed' },
  ]);
  const text = describeChapterSummary(manual);
  assert.match(text, /仍需人工/);
  assert.match(text, /1 个任务点失败可重试/);
});

test('断点续跑：跳过已成功任务点，但整章未完成时不信任全部跳过', async () => {
  const { planChapterPoints } = await import('../services/chapterProgress.ts');
  const jobs = [
    { key: 'v1', label: 'video · 第 1 节' },
    { key: 'd1', label: 'document · 讲义' },
    { key: 'w1', label: 'work · 章节测验' },
  ];
  // 章节已完成 → 全部跳过
  assert.deepEqual(planChapterPoints(jobs, {}, true).map((i) => i.skip), [true, true, true]);
  // 只跳过上一次成功的那一个
  assert.deepEqual(planChapterPoints(jobs, { v1: 'done', d1: 'failed' }, false).map((i) => i.skip), [true, false, false]);
  // 记录说全都成功但章节未完成 → 视为记录过期，全部重跑
  assert.deepEqual(planChapterPoints(jobs, { v1: 'done', d1: 'done', w1: 'done' }, false).map((i) => i.skip), [false, false, false]);
  // 无记录时全部执行
  assert.deepEqual(planChapterPoints(jobs, {}, false).map((i) => i.skip), [false, false, false]);
});

test('断点续跑存储：写入累加尝试次数、按任务隔离、完成后清理', async () => {
  const fs = await import('node:fs');
  const os = await import('node:os');
  const path = await import('node:path');
  if (!process.env.STUDY_DATA_DIR) {
    process.env.STUDY_DATA_DIR = fs.mkdtempSync(path.join(os.tmpdir(), 'study-chapter-resume-'));
  }
  const resume = await import('../services/chapterResume.ts');
  const { all } = await import('../db.ts');
  const taskId = `resume-test-${Date.now()}`;

  resume.savePointState(taskId, { key: 'v1', label: 'video · 第 1 节', outcome: 'done' });
  resume.savePointState(taskId, { key: 'd1', label: 'document · 讲义', outcome: 'failed', message: 'HTTP 503' });
  assert.deepEqual(resume.loadPointStates(taskId), { d1: 'failed', v1: 'done' });

  // 同一任务点再次失败：状态更新、attempts 累加
  resume.savePointState(taskId, { key: 'd1', label: 'document · 讲义', outcome: 'failed', message: 'HTTP 504' });
  const row = all<{ attempts: number; message: string }>(
    'SELECT attempts, message FROM chapter_points WHERE task_id = ? AND point_key = ?', taskId, 'd1',
  )[0];
  assert.equal(row.attempts, 2);
  assert.equal(row.message, 'HTTP 504');

  // 其他任务不受影响
  assert.deepEqual(resume.loadPointStates(`${taskId}-other`), {});

  // 章节确认完成后清空，避免残留过期断点
  resume.clearPointStates(taskId);
  assert.deepEqual(resume.loadPointStates(taskId), {});
});
