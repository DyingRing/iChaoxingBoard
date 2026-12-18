import test from 'node:test';
import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import { buildVideoEnc, buildVideoLogUrl, isVideoPassed, normalizePlayTime, normalizeVideoDuration } from '../services/videoProgress.ts';

test('视频进度：通过状态与时长/已播放时间归一化', () => {
  assert.equal(isVideoPassed({ isPassed: true }), true);
  assert.equal(isVideoPassed({ pass: 'true' }), true);
  assert.equal(isVideoPassed({ isPassed: 'false' }), false);
  assert.equal(isVideoPassed({ isPassed: 0 }), false);
  assert.equal(normalizeVideoDuration(1234), 1234);
  assert.equal(normalizeVideoDuration(1234000), 1234);
  assert.equal(normalizeVideoDuration('bad'), 0);
  assert.equal(normalizePlayTime(45000, 1000), 45);
  assert.equal(normalizePlayTime(45, 1000), 45);
  assert.equal(normalizePlayTime(999999, 1000), 999);
});

test('视频进度：enc 与上报 URL 参数符合学习通协议', () => {
  const input = {
    clazzId: '100', uid: '200', jobid: 'job-1', objectId: 'obj-1',
    playingTime: 45, duration: 1000, courseId: 'course-1', cpi: 'cpi-1',
    dtoken: 'dt-1', otherInfo: 'nodeId_1', dtype: 'Video' as const, now: 1700000000000,
  };
  const expected = crypto.createHash('md5')
    .update('[100][200][job-1][obj-1][45000][d_yHJ!$pdA~5][1000000][0_1000]')
    .digest('hex');
  assert.equal(buildVideoEnc(input), expected);
  const url = new URL(buildVideoLogUrl(input));
  assert.equal(url.pathname, '/mooc-ans/multimedia/log/a/cpi-1/dt-1');
  assert.equal(url.searchParams.get('clazzId'), '100');
  assert.equal(url.searchParams.get('playingTime'), '45');
  assert.equal(url.searchParams.get('duration'), '1000');
  assert.equal(url.searchParams.get('courseId'), 'course-1');
  assert.equal(url.searchParams.get('dtype'), 'Video');
  assert.equal(url.searchParams.get('enc'), expected);
});
