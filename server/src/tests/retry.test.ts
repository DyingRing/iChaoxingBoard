import test from 'node:test';
import assert from 'node:assert/strict';
import { isRetryableMethod, parseRetryAfter, retryDelayMs } from '../chaoxing/retry.ts';

test('请求重试：Retry-After 支持秒数与 HTTP 日期并限制上限', () => {
  const now = Date.parse('2026-12-18T02:00:00.000Z');
  assert.equal(parseRetryAfter('3', now), 3000);
  assert.equal(parseRetryAfter('Fri, 18 Dec 2026 02:00:09 GMT', now), 9000);
  assert.equal(parseRetryAfter('999', now), 60000);
  assert.equal(parseRetryAfter('bad', now), undefined);
});

test('请求重试：指数退避、429 加倍与抖动边界', () => {
  const noJitter = { random: () => 0 };
  assert.equal(retryDelayMs(1, noJitter), 375);
  assert.equal(retryDelayMs(2, noJitter), 750);
  assert.equal(retryDelayMs(1, { ...noJitter, status: 429 }), 750);
  assert.equal(retryDelayMs(3, { retryAfterMs: 5000, ...noJitter }), 5000);
  assert.equal(retryDelayMs(99, noJitter), 11250);
});

test('请求重试：POST 默认不自动重试，GET 可重试，显式 retry 可覆盖', () => {
  assert.equal(isRetryableMethod('GET'), true);
  assert.equal(isRetryableMethod('head'), true);
  assert.equal(isRetryableMethod('POST'), false);
  assert.equal(isRetryableMethod('POST', true), true);
  assert.equal(isRetryableMethod('GET', false), false);
});
