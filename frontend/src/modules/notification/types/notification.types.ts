export type NotificationType = 'study' | 'knowledge' | 'recording' | 'ocr' | 'bot' | 'model' | 'system';
export type NotificationLevel = 'info' | 'success' | 'warning' | 'error';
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
}
export interface NotificationFilters {
  type: NotificationType | '';
  read: 'all' | 'unread' | 'read';
  keyword: string;
}
export interface NotificationQuery {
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
  batchDelete(ids: string[]): Promise<void>;
}
