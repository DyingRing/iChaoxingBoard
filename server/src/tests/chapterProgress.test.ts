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
