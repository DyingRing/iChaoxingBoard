/** HTTP 领域错误：路由和服务只抛出语义错误，由 app.ts 统一转换为 JSON 响应。 */
export class HttpError extends Error {
  constructor(public readonly status: number, public readonly code: string, message: string) {
    super(message);
    this.name = 'HttpError';
  }
}

export class ValidationError extends HttpError {
  constructor(message: string) { super(400, 'validation_error', message); }
}

export class NotFoundError extends HttpError {
  constructor(message = '资源不存在') { super(404, 'not_found', message); }
}

export class ConflictError extends HttpError {
  constructor(message: string) { super(409, 'conflict', message); }
}
