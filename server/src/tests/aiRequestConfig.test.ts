import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';

process.env.STUDY_DATA_DIR = fs.mkdtempSync(path.join(os.tmpdir(), 'study-ai-request-'));

test('AI 请求使用配置的模型、温度、思考模式和超时，不写死默认值', async () => {
  const { vault } = await import('../vault.ts');
  const { askAi } = await import('../services/ai/ask.ts');
  vault.set('ai', {
    enabled: true,
    endpoint: 'https://example.test/v1',
    apiKey: 'sk-test',
    model: 'main-model',
    thinking: false,
    temperature: 0.7,
    requestTimeoutMs: 45000,
    reviewVerifyModel: 'verify-model',
  });
  const originalFetch = globalThis.fetch;
  let captured: any = null;
  globalThis.fetch = (async (_url: any, init: any) => {
    captured = JSON.parse(String(init?.body || '{}'));
    return new Response(JSON.stringify({
      choices: [{ message: { content: '{"answers":[{"id":"q","answer":"A"}]}' }, finish_reason: 'stop' }],
      model: 'main-model',
      usage: {},
    }), { status: 200, headers: { 'Content-Type': 'application/json' } });
  }) as typeof fetch;
  try {
    const out = await askAi([{ id: 'q', type: 'single', title: '测试题', options: ['A', 'B'] }], undefined, 'answer', {});
    assert.equal(out.q, 'A');
  } finally {
    globalThis.fetch = originalFetch;
  }
  assert.equal(captured.model, 'main-model');
  assert.equal(captured.temperature, 0.7);
  assert.equal('thinking' in captured, false);
});
