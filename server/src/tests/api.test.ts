import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import type { AddressInfo } from 'node:net';

process.env.STUDY_DATA_DIR = fs.mkdtempSync(path.join(os.tmpdir(), 'study-api-test-'));
process.env.STUDY_WEB_DIST = path.join(process.env.STUDY_DATA_DIR, 'no-web-dist');
const { createApp } = await import('../app.ts');

test('API 契约：健康检查、任务创建/更新、校验错误与设置读取', async () => {
  const server = createApp().listen(0, '127.0.0.1');
  await new Promise<void>((resolve) => server.once('listening', () => resolve()));
  const { port } = server.address() as AddressInfo;
  const base = `http://127.0.0.1:${port}/api`;
  try {
    const health = await fetch(`${base}/health`);
    assert.equal(health.status, 200);
    const healthJson = await health.json() as any;
    assert.equal(healthJson.ok, true);
    assert.equal(healthJson.name, '课序');

    const bad = await fetch(`${base}/tasks`, {
      method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ title: '  ' }),
    });
    assert.equal(bad.status, 400);
    const badJson = await bad.json() as any;
    assert.equal(badJson.code, 'validation_error');

    const created = await fetch(`${base}/tasks`, {
      method: 'POST', headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ title: '契约测试任务', estimated_minutes: 40 }),
    });
    assert.equal(created.status, 201);
    const createdJson = await created.json() as any;
    const id = createdJson.task.id as string;
    assert.equal(createdJson.task.title, '契约测试任务');
    assert.equal(createdJson.task.source, 'manual');

    const patched = await fetch(`${base}/tasks/${encodeURIComponent(id)}`, {
      method: 'PATCH', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ pinned: true }),
    });
    assert.equal(patched.status, 200);
    const patchedJson = await patched.json() as any;
    assert.equal(patchedJson.task.pinned, true);

    const list = await fetch(`${base}/tasks?status=active`);
    assert.equal(list.status, 200);
    const listJson = await list.json() as any;
    assert.ok(listJson.tasks.some((task: any) => task.id === id));

    const dashboard = await fetch(`${base}/dashboard`);
    assert.equal(dashboard.status, 200);
    const dashboardJson = await dashboard.json() as any;
    assert.equal(typeof dashboardJson.stats.active, 'number');

    const settings = await fetch(`${base}/settings`);
    assert.equal(settings.status, 200);
    const settingsJson = await settings.json() as any;
    assert.equal(settingsJson.ai.hasApiKey, false);
    assert.equal(settingsJson.ai.thinking, true);
    assert.equal(settingsJson.ai.temperature, 0.1);
    assert.equal(settingsJson.ai.requestTimeoutMs, 120000);
    assert.equal(settingsJson.ai.reviewTranscribeModel, '');

    const aiPatch = await fetch(`${base}/settings/ai`, {
      method: 'PATCH', headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        enabled: true,
        endpoint: 'https://example.test/v1',
        model: 'main-model',
        apiKey: 'sk-test',
        autoSubmit: false,
        thinking: false,
        temperature: 0.7,
        requestTimeoutMs: 45000,
        reviewTranscribeModel: 'vision-model',
        reviewVerifyModel: 'verify-model',
        reviewArbitrateModel: 'arbitrate-model',
      }),
    });
    assert.equal(aiPatch.status, 200);
    const aiPatchJson = await aiPatch.json() as any;
    assert.equal(aiPatchJson.ai.model, 'main-model');
    assert.equal(aiPatchJson.ai.thinking, false);
    assert.equal(aiPatchJson.ai.temperature, 0.7);
    assert.equal(aiPatchJson.ai.requestTimeoutMs, 45000);
    assert.equal(aiPatchJson.ai.reviewTranscribeModel, 'vision-model');
    assert.equal(aiPatchJson.ai.reviewVerifyModel, 'verify-model');
    assert.equal(aiPatchJson.ai.reviewArbitrateModel, 'arbitrate-model');
    assert.equal(aiPatchJson.ai.hasApiKey, true);
    assert.equal('apiKey' in aiPatchJson.ai, false);
    const settingsAfter = await (await fetch(`${base}/settings`)).json() as any;
    assert.equal(settingsAfter.ai.model, 'main-model');
    assert.equal(settingsAfter.ai.temperature, 0.7);
    assert.equal(settingsAfter.ai.reviewVerifyModel, 'verify-model');
  } finally {
    await new Promise<void>((resolve) => server.close(() => resolve()));
  }
});
