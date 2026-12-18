import test from 'node:test';
import assert from 'node:assert/strict';
import { CookieJar } from '../chaoxing/client.ts';

test('CookieJar：响应 Set-Cookie 更新时返回 changed，未变化不触发持久化', () => {
  const jar = new CookieJar('a=1; b=2');
  const first = new Response('', { headers: { 'set-cookie': 'a=1; Path=/; HttpOnly' } });
  assert.equal(jar.addFromResponse(first), false);
  const second = new Response('', { headers: { 'set-cookie': 'a=9; Path=/' } });
  assert.equal(jar.addFromResponse(second), true);
  assert.equal(jar.get('a'), '9');
  assert.equal(jar.get('b'), '2');
});
