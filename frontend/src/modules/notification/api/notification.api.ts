import { apiRequest } from '@/shared/api/client';
import { createMockNotificationApi } from '../mocks/notification.mock';
import type { Notification, NotificationApi, NotificationPage, NotificationSummary } from '../types/notification.types';

export const notificationDemoMode = import.meta.env.VITE_NOTIFICATION_MODE !== 'api';

export function createNotificationApi(token: string): NotificationApi {
  if (notificationDemoMode) return createMockNotificationApi();
  const request = <T>(path: string, options?: RequestInit) => apiRequest<T>(`/notifications${path}`, options, token);
  const patch = (path: string) => request<void>(path, { method: 'PATCH' });
  const batch = (path: string, ids: string[]) => request<void>(path, { method: 'POST', body: JSON.stringify({ ids }) });
  return {
    list(query) {
      const params = new URLSearchParams({ page: String(query.page), pageSize: String(query.pageSize) });
      if (query.type) params.set('type', query.type);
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
    batchDelete: ids => batch('/batch-delete', ids)
  };
}
