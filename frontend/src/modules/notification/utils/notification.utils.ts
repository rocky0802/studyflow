import type { NotificationLevel, NotificationType } from '../types/notification.types';
import { businessDate, formatBusinessTime } from '../../../shared/utils/businessTime';

export const statusLabels:Record<string,string>={PENDING:'等待发送（遵守免打扰设置）',SENDING:'提交中',SENT:'SMTP 已接受，未确认送达',FAILED:'发送失败',
  RETRY_WAITING:'连接失败，等待重试',SKIPPED:'已过期',CANCELLED:'已取消',UNKNOWN:'发送结果未知，请勿重复发送'};

export const notificationTypes = {
  study: { label: '学习提醒', icon: 'clock', action: '查看学习任务' },
  knowledge: { label: '知识库通知', icon: 'book', action: '前往知识库' },
  scheduled_task: { label: '定时任务', icon: 'clock', action: '查看任务' },
  recording: { label: '音频与录音', icon: 'mic', action: '查看详情' },
  ocr: { label: '知识库 OCR', icon: 'scan', action: '查看识别资料' },
  bot: { label: 'QQ Bot 通知', icon: 'bot', action: '查看 Bot 配置' },
  model: { label: '模型服务', icon: 'layers', action: '配置模型服务' },
  system: { label: '账号安全', icon: 'bell', action: '前往个人中心' },
  chat: { label: 'AI 对话', icon: 'message', action: '前往 AI 对话' },
  mail: { label: '邮件收发', icon: 'mail', action: '前往邮件收发' }
} as const satisfies Record<NotificationType, { label: string; icon: string; action: string }>;
export const notificationLevels: Record<NotificationLevel, string> = { info: '普通信息', success: '处理完成', warning: '需要留意', error: '服务异常', security: '安全通知' };

const internalPaths = new Set(['/dashboard', '/chat', '/knowledge', '/recording', '/ocr', '/notes', '/bot', '/scheduler', '/providers', '/settings', '/notifications', '/mail']);
/** Exact existing paths only; reject external/protocol-relative URLs, encoded paths and arbitrary queries. */
export function safeNotificationUrl(value?: string): string | undefined {
  if (!value || !value.startsWith('/') || value.startsWith('//') || /[\\\s%]/.test(value)) return undefined;
  if (/^\/recording\/[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/.test(value)) return value;
  if (value === '/profile' || /^\/(knowledge\/|chat\?conversation=|scheduler\?task=)[a-zA-Z0-9_-]{1,36}$/.test(value)) return value;
  const [path] = value.split(/[?#]/);
  if (!path || !internalPaths.has(path)) return undefined;
  if (value !== path && value !== '/settings?section=notifications') return undefined;
  return value;
}
export function dateGroup(iso: string, now = new Date()): string {
  const date = businessDate(iso);
  const days = (Date.parse(businessDate(now)) - Date.parse(date)) / 86400000;
  return !Number.isFinite(days) ? '时间未知' : days === 0 ? '今天' : days === 1 ? '昨天' : date;
}
export function formatNotificationTime(iso: string, _zone?: string): string {
  const group = dateGroup(iso);
  return group === '时间未知' ? group : formatBusinessTime(iso, group === '今天' ? 'time' : 'short');
}
const results: Record<string, string> = {
  STAGED: '通知已创建', SKIPPED: '未触发通知', STAGING_FAILED: '通知处理失败',
  EMAIL_QUEUED: '邮件已入队', QQ_QUEUED: 'QQ 已入队', EMAIL_QQ_QUEUED: '邮件和 QQ 已入队',
  QQ_SKIPPED: 'QQ 不可用，已跳过', EMAIL_QUEUED_QQ_SKIPPED: '邮件已入队，QQ 不可用，已跳过',
};
export function notificationResultLabel(result?: string) {
  return result ? results[result] || result : '无通知记录';
}
export function deliveryLabel(channel: 'email' | 'qq', state: string, sentAt?: string) {
  const label = channel === 'qq' && state === 'SENT' ? 'QQ 接口已接受，未确认送达' : statusLabels[state] || state;
  return sentAt ? `${label} · ${formatBusinessTime(sentAt)}` : label;
}
export function badgeCount(count: number) { return count > 99 ? '99+' : String(count); }
