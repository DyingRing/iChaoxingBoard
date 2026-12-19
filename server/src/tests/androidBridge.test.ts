import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';

process.env.STUDY_DATA_DIR = fs.mkdtempSync(path.join(os.tmpdir(), 'study-android-bridge-'));
process.env.STUDY_ANDROID_SHELL = '1';
process.env.STUDY_ANDROID_BRIDGE_TOKEN = 'bridge-test-token';
const { createApp } = await import('../app.ts');
const { playVideoOnAndroid, resetAndroidVideoRequestsForTest } = await import('../services/androidVideo.ts');
const { vault } = await import('../vault.ts');

test('Android 视频桥：无 token 拒绝，带 token 才能读取播放配置与 Cookie', async () => {
  const server = createApp().listen(0, '127.0.0.1');
  await new Promise<void>((resolve) => server.once('listening', () => resolve()));
  const port = (server.address() as any).port;
  const base = `http://127.0.0.1:${port}`;
  resetAndroidVideoRequestsForTest();
  const pending = playVideoOnAndroid({
    cookies: { _uid: 'secret-uid' },
    course: { sourceId: 'c1', classId: 'cl1', cpi: 'cpi1' },
    knowledgeId: 'k1', objectId: 'o1',
  });
  try {
    const noToken = await fetch(`${base}/api/android/video/pending`);
    assert.equal(noToken.status, 403);
    const cookieNoToken = await fetch(`${base}/api/android/video/cookies`, {
      method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ cookie: '_uid=web-uid' }),
    });
    assert.equal(cookieNoToken.status, 403);
    const cookieSync = await fetch(`${base}/api/android/video/cookies`, {
      method: 'POST', headers: { 'Content-Type': 'application/json', 'X-Study-Bridge-Token': 'bridge-test-token' },
      body: JSON.stringify({ cookie: '_uid=web-uid; UID=web-uid; fid=web-fid' }),
    });
    assert.equal(cookieSync.status, 200);
    assert.equal((await cookieSync.json() as any).ok, true);
    assert.equal((vault.get<any>('chaoxingCookies', {}))._uid, 'web-uid');
    assert.equal((vault.get<any>('chaoxingCookies', {})).fid, 'web-fid');
    const good = await fetch(`${base}/api/android/video/pending`, { headers: { 'X-Study-Bridge-Token': 'bridge-test-token' } });
    assert.equal(good.status, 200);
    const list = await good.json() as any;
    assert.ok(list.request?.id);
    const config = await fetch(`${base}/api/android/video/requests/${list.request.id}`, { headers: { 'X-Study-Bridge-Token': 'bridge-test-token' } });
    assert.equal(config.status, 200);
    const data = await config.json() as any;
    assert.equal(data.request.cookies._uid, 'secret-uid');
    await fetch(`${base}/api/android/video/requests/${list.request.id}/result`, {
      method: 'POST', headers: { 'Content-Type': 'application/json', 'X-Study-Bridge-Token': 'bridge-test-token' },
      body: JSON.stringify({ passed: true, message: 'test' }),
    });
    assert.equal((await pending).passed, true);
  } finally {
    resetAndroidVideoRequestsForTest();
    await new Promise<void>((resolve) => server.close(() => resolve()));
  }
});
