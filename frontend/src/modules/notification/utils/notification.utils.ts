import type { NotificationLevel, NotificationType } from '../types/notification.types';

export const notificationTypes = {
  study: { label: '学习提醒', icon: 'clock', action: '查看学习任务' },
  knowledge: { label: '知识库通知', icon: 'book', action: '前往知识库' },
  recording: { label: '智能录音', icon: 'mic', action: '前往智能录音' },
  ocr: { label: 'OCR 通知', icon: 'scan', action: '前往 OCR 识别' },
  bot: { label: 'QQ Bot 通知', icon: 'bot', action: '查看 Bot 配置' },
  model: { label: '模型服务', icon: 'layers', action: '配置模型服务' },
  system: { label: '系统通知', icon: 'bell', action: '前往系统设置' }
} as const satisfies Record<NotificationType, { label: string; icon: string; action: string }>;
export const notificationLevels: Record<NotificationLevel, string> = { info: '普通信息', success: '处理完成', warning: '需要留意', error: '服务异常' };

const internalPaths = new Set(['/dashboard', '/chat', '/knowledge', '/recording', '/ocr', '/notes', '/bot', '/scheduler', '/providers', '/settings', '/notifications']);
/** Exact existing paths only; reject external/protocol-relative URLs, encoded paths and arbitrary queries. */
export function safeNotificationUrl(value?: string): string | undefined {
  if (!value || !value.startsWith('/') || value.startsWith('//') || /[\\\s%]/.test(value)) return undefined;
  const [path] = value.split(/[?#]/);
  if (!path || !internalPaths.has(path)) return undefined;
  if (value !== path && value !== '/settings?section=notifications') return undefined;
  return value;
}
export function dateGroup(iso: string, now = new Date()): string {
  const start = new Date(now.getFullYear(), now.getMonth(), now.getDate());
  const yesterday = new Date(start); yesterday.setDate(yesterday.getDate() - 1);
  const week = new Date(start); week.setDate(week.getDate() - 6);
  const value = Date.parse(iso);
  if (value >= start.getTime()) return '今天';
  if (value >= yesterday.getTime()) return '昨天';
  return value >= week.getTime() ? '最近七天' : '更早';
}
export function formatNotificationTime(iso: string): string {
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return '时间未知';
  return dateGroup(iso) === '今天' ? date.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', hour12: false }) : date.toLocaleString([], { month: 'numeric', day: 'numeric', hour: '2-digit', minute: '2-digit', hour12: false });
}
export function badgeCount(count: number) { return count > 99 ? '99+' : String(count); }
