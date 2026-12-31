export type NotificationType = 'study' | 'knowledge' | 'recording' | 'ocr' | 'bot' | 'model' | 'system' | 'chat' | 'mail' | 'scheduled_task';
export type NotificationLevel = 'info' | 'success' | 'warning' | 'error' | 'security';
export interface Notification {
  id: string;
  type: NotificationType;
  level: NotificationLevel;
  title: string;
  content: string;
  summary?: string;
  source?: string;
  read: boolean;
  createdAt: string;
  readAt?: string;
  businessId?: string;
  businessType?: string;
  actionUrl?: string;
  unavailable?: boolean;
  emailState?: string;
  taskOrigin?: {
    executionId: string;
    taskName: string;
    triggerType: import('../../tasks/types/tasks').TriggerType;
    scheduledAt?: string;
    startedAt?: string;
    finishedAt?: string;
    notificationResult?: string;
    emailSentAt?: string;
    qqState?: string;
    qqSentAt?: string;
  };
}
export interface NotificationFilters {
  level: NotificationLevel | '';
  type: NotificationType | '';
  read: 'all' | 'unread' | 'read';
  keyword: string;
}
export interface NotificationQuery {
  level?: NotificationLevel | '';
  page: number;
  pageSize: number;
  type?: NotificationType | '';
  read?: boolean;
  keyword?: string;
}
export interface NotificationPage { items: Notification[]; total: number }
export interface NotificationSummary { totalCount: number; unreadCount: number; readCount: number }
export interface NotificationApi {
  list(query: NotificationQuery): Promise<NotificationPage>;
  summary(): Promise<NotificationSummary>;
  unreadCount(): Promise<number>;
  detail(id: string): Promise<Notification>;
  markRead(id: string, read: boolean): Promise<void>;
  markAllRead(): Promise<void>;
  remove(id: string): Promise<void>;
  batchRead(ids: string[]): Promise<void>;
  batchUnread(ids: string[]): Promise<void>;
  clear(all: boolean): Promise<void>;
  batchDelete(ids: string[]): Promise<void>;
}
export interface Preferences {
  inApp: boolean; browser: boolean; sound: boolean; email: boolean; qqBot: boolean;
  accountId: string; botId: string; recipient: string;
  quiet: boolean; start: string; end: string; timezone: string;
  events: Record<string, boolean>; labels: Record<string, string>;
}
interface Channel { id: string; label: string; status: string }
export interface Channels { accounts: Channel[]; bots: Channel[]; verifiedEmail: string; qqAvailable: boolean; qqReason: string }
