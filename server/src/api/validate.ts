import type { NextFunction, Request, Response } from 'express';
import { z } from 'zod';

export function validateBody<T>(schema: z.ZodType<T>) {
  return (req: Request, res: Response, next: NextFunction) => {
    const parsed = schema.safeParse(req.body);
    if (!parsed.success) {
      const first = parsed.error.issues[0];
      const path = first?.path?.length ? `${first.path.join('.')}: ` : '';
      return res.status(400).json({ error: `${path}${first?.message || '请求参数不正确'}`, code: 'validation_error' });
    }
    req.body = parsed.data;
    next();
  };
}

export const loginSchema = z.object({
  username: z.string().trim().min(1, '请输入学习通账号'),
  password: z.string().min(1, '请输入学习通密码'),
});

export const createTaskSchema = z.object({
  title: z.string().trim().min(1, '任务标题不能为空'),
  description: z.string().optional(),
  deadline: z.string().nullable().optional(),
  courseId: z.string().nullable().optional(),
  courseName: z.string().optional(),
  pinned: z.boolean().optional(),
  priority: z.number().optional(),
  estimated_minutes: z.number().optional(),
});
