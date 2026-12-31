import { notificationRequest as apiRequest } from './transport';
import type { Notification, NotificationApi, NotificationPage, NotificationSummary } from '../types/notification.types';

export function createNotificationApi(token: string): NotificationApi {
  const request = <T>(path: string, options?: RequestInit) => apiRequest<T>(`/notifications${path}`, options, token);
  const patch = (path: string) => request<void>(path, { method: 'PATCH' });
  const batch = (path: string, ids: string[]) => request<void>(path, { method: 'POST', body: JSON.stringify({ ids }) });
  return {
    list(query) {
      const params = new URLSearchParams({ page: String(query.page), pageSize: String(query.pageSize) });
      if (query.type) params.set('type', query.type);
      if (query.level) params.set('level', query.level);
      if (query.read !== undefined) params.set('read', String(query.read));
      if (query.keyword) params.set('keyword', query.keyword);
      return request<NotificationPage>(`?${params}`);
    },
    summary: () => request<NotificationSummary>('/summary'),
    unreadCount: async () => (await request<{ unreadCount: number }>('/unread-count')).unreadCount,
    detail: id => request<Notification>(`/${encodeURIComponent(id)}`),
    markRead: (id, read) => patch(`/${encodeURIComponent(id)}/${read ? 'read' : 'unread'}`),
    markAllRead: () => patch('/read-all'),
    remove: id => request<void>(`/${encodeURIComponent(id)}`, { method: 'DELETE' }),
    batchRead: ids => batch('/batch-read', ids),
    batchUnread: ids => batch('/batch-unread', ids),
    clear: all => request<void>(all ? '/all?confirm=true' : '/read', { method: 'DELETE' }),
    batchDelete: ids => batch('/batch-delete', ids)
  };
}
