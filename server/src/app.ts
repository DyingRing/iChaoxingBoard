import fs from 'node:fs';
import path from 'node:path';
import express from 'express';
import { api } from './api/index.ts';
import { WEB_DIST, APP_NAME, APP_VERSION } from './config.ts';
import { AuthError } from './chaoxing/client.ts';
import { ZodError } from 'zod';
import { HttpError } from './core/errors.ts';

/** 构造 HTTP 应用；不启动监听、不启动后台定时任务，便于测试和复用。 */
export function createApp() {
  const app = express();
  app.disable('x-powered-by');
  app.use(express.json({ limit: '2mb' }));
  app.use('/api', api);

  if (fs.existsSync(WEB_DIST)) {
    app.use(express.static(WEB_DIST, { index: false, maxAge: '1h' }));
    app.use((req, res, next) => {
      if (req.method === 'GET' && !req.path.startsWith('/api')) {
        return res.sendFile(path.join(WEB_DIST, 'index.html'));
      }
      return next();
    });
  } else {
    app.get('/', (_req, res) => res.json({ name: APP_NAME, version: APP_VERSION, message: '前端尚未构建，请先运行 npm run build；开发模式请打开 Vite 地址。' }));
  }

  app.use((error: Error, _req: any, res: any, _next: any) => {
    if (res.headersSent) return;
    const status = error instanceof AuthError ? 401 : error instanceof HttpError ? error.status : error instanceof ZodError ? 400 : (error as any)?.status && Number((error as any).status) < 500 ? Number((error as any).status) : 500;
    const message = error instanceof ZodError ? (error.issues[0]?.message || '请求参数不正确') : (error?.message || '服务内部错误');
    if (status >= 500) console.error('[api]', error);
    const code = error instanceof HttpError ? error.code : status === 400 ? 'bad_request' : status === 404 ? 'not_found' : status === 409 ? 'conflict' : 'internal_error';
    res.status(status).json({ error: message, code });
  });

  return app;
}
