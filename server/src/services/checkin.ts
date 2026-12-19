import { parseActiveList } from '../chaoxing/parsers.ts';

/** 课堂签到预览：所有签到都必须由用户在官方页面/明确确认后完成，不自动绕过验证码、定位或人脸。 */

export type CheckinKind = 'gesture' | 'location' | 'qr' | 'face' | 'code' | 'other';

export interface CheckinPreview {
  id: string;
  title: string;
  kind: CheckinKind;
  status: number;
  requiresManualConfirmation: true;
  reason: string;
  actions: string[];
  raw: any;
}

function classifyActivity(raw: any, title: string): { kind: CheckinKind; reason: string; actions: string[] } {
  const text = `${title} ${JSON.stringify(raw || {})}`;
  if (/人脸|face/i.test(text)) return { kind: 'face', reason: '人脸核验不能自动绕过，请在学习通官方页面完成', actions: ['打开学习通活动列表', '人工完成人脸核验'] };
  if (/二维码|扫码|qr/i.test(text)) return { kind: 'qr', reason: '二维码签到需要实时二维码，不能预生成或代扫', actions: ['打开学习通活动列表', '人工扫码确认'] };
  if (/位置|定位|经纬度|location|address/i.test(text)) return { kind: 'location', reason: '位置签到依赖真实定位，不能伪造位置', actions: ['打开学习通活动列表', '在官方页面人工确认位置'] };
  if (/手势|gesture/i.test(text)) return { kind: 'gesture', reason: '手势/图案签到需要本人按页面提示完成', actions: ['打开学习通活动列表', '人工完成手势'] };
  if (/验证码|口令|数字|code/i.test(text)) return { kind: 'code', reason: '签到口令/验证码必须由本人输入', actions: ['打开学习通活动列表', '人工输入口令'] };
  return { kind: 'other', reason: '签到活动默认转人工，不自动提交', actions: ['打开学习通活动列表', '核对活动要求后人工确认'] };
}

export function buildCheckinPreview(json: any): CheckinPreview[] {
  return parseActiveList(json).map((activity) => {
    const info = classifyActivity(activity.raw, activity.title);
    return {
      id: activity.id,
      title: activity.title,
      kind: info.kind,
      status: activity.status,
      requiresManualConfirmation: true,
      reason: info.reason,
      actions: info.actions,
      raw: activity.raw,
    };
  });
}

/** 任何自动提交调用都必须显式带上用户确认；否则直接拒绝，避免默认自动化误触签到。 */
export function assertManualCheckinConfirmation(confirmed: boolean, kind: CheckinKind): void {
  if (!confirmed) throw new Error(`签到 ${kind} 必须由用户在官方页面明确确认，不自动提交`);
}
