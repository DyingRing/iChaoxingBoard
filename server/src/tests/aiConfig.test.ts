import test from 'node:test';
import assert from 'node:assert/strict';

test('AI 配置解析：草稿检查模型留空时回退主模型，不依赖固定模型名', async () => {
  const { resolveReviewModels, resolveMainModel, clampTemperature, resolveAiTimeoutMs } = await import('../services/ai/defaults.ts');
  assert.equal(resolveMainModel({}), 'deepseek-chat');
  assert.equal(resolveMainModel({ model: '  my-main  ' }), 'my-main');
  assert.deepEqual(resolveReviewModels({ model: 'my-main' }), {
    transcribe: 'my-main', verify: 'my-main', arbitrate: 'my-main',
  });
  assert.deepEqual(resolveReviewModels({
    model: 'my-main',
    reviewTranscribeModel: 'my-vision',
    reviewVerifyModel: 'my-verify',
    reviewArbitrateModel: 'my-arbitrate',
  }), {
    transcribe: 'my-vision', verify: 'my-verify', arbitrate: 'my-arbitrate',
  });
  assert.deepEqual(resolveReviewModels({ model: 'my-main', reviewVerifyModel: 'my-verify' }), {
    transcribe: 'my-main', verify: 'my-verify', arbitrate: 'my-verify',
  });
  assert.equal(clampTemperature(undefined), 0.1);
  assert.equal(clampTemperature(9), 2);
  assert.equal(clampTemperature(-1), 0);
  assert.equal(resolveAiTimeoutMs(undefined), 120000);
  assert.equal(resolveAiTimeoutMs(1), 5000);
  assert.equal(resolveAiTimeoutMs(9999999), 600000);
});
