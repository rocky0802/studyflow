import { computed, reactive, ref } from 'vue';
import { defineStore } from 'pinia';
import { createNotificationApi, notificationDemoMode } from '../api/notification.api';
import { createNotificationPolling } from '../services/notification-stream';
import type { Notification, NotificationApi, NotificationFilters, NotificationQuery, NotificationSummary } from '../types/notification.types';

export const useNotificationStore = defineStore('studyflow-notifications', () => {
  const notifications = ref<Notification[]>([]);
  const recentNotifications = ref<Notification[]>([]);
  const summary = reactive<NotificationSummary>({ totalCount: 0, unreadCount: 0, readCount: 0 });
  const loading = ref(false);
  const initialized = ref(false);
  const busy = ref(false);
  const error = ref('');
  const actionError = ref('');
  const notice = ref('');
  const detail = ref<Notification | null>(null);
  const detailLoading = ref(false);
  const detailError = ref('');
  const detailOpen = ref(false);
  const selectedIds = ref<string[]>([]);
  const selectionMode = ref(false);
  const filters = reactive<NotificationFilters>({ type: '', read: 'all', keyword: '' });
  const pagination = reactive({ page: 1, pageSize: 10, total: 0 });
  const totalPages = computed(() => Math.max(1, Math.ceil(pagination.total / pagination.pageSize)));
  const unreadCount = computed(() => summary.unreadCount);
  const readCount = computed(() => summary.readCount);
  const totalCount = computed(() => summary.totalCount);
  let owner = '';
  let api: NotificationApi | undefined;
  let epoch = 0;
  let fetchSequence = 0;
  let detailSequence = 0;
  let pending: { key: string; promise: Promise<void> } | undefined;
  const pollMs = Number(import.meta.env.VITE_NOTIFICATION_POLL_INTERVAL || 0);
  const transport = createNotificationPolling(pollMs);

  function query(): NotificationQuery {
    return { page: pagination.page, pageSize: pagination.pageSize, type: filters.type, keyword: filters.keyword, read: filters.read === 'all' ? undefined : filters.read === 'read' };
  }

  async function fetchNotifications(force = false): Promise<void> {
    if (!api) return;
    const client = api;
    const scope = epoch;
    const params = query();
    const key = JSON.stringify(params);
    if (!force && pending?.key === key) return pending.promise;
    const sequence = ++fetchSequence;
    loading.value = true;
    error.value = '';
    const promise = (async () => {
      try {
        const [page, counts, recent] = await Promise.all([client.list(params), client.summary(), client.list({ page: 1, pageSize: 5 })]);
        if (scope !== epoch || sequence !== fetchSequence) return;
        if (params.page > 1 && !page.items.length) {
          pagination.page = Math.max(1, Math.ceil(page.total / pagination.pageSize));
          await fetchNotifications(true);
          return;
        }
        notifications.value = [...new Map(page.items.map(item => [item.id, item])).values()].sort((a, b) => Date.parse(b.createdAt) - Date.parse(a.createdAt));
        recentNotifications.value = [...new Map(recent.items.map(item => [item.id, item])).values()];
        pagination.total = page.total;
        Object.assign(summary, counts);
        selectedIds.value = selectedIds.value.filter(id => notifications.value.some(item => item.id === id));
        initialized.value = true;
      } catch (cause) {
        if (scope === epoch && sequence === fetchSequence) error.value = cause instanceof Error ? cause.message : '消息加载失败，请重试。';
      } finally {
        if (scope === epoch && sequence === fetchSequence) { loading.value = false; pending = undefined; }
      }
    })();
    pending = { key, promise };
    return promise;
  }

  async function initialize(token: string) {
    if (!token) { resetNotificationState(); return; }
    if (owner !== token) {
      resetNotificationState();
      owner = token;
      api = createNotificationApi(token);
    }
    if (!initialized.value) await fetchNotifications();
    if (owner === token && !notificationDemoMode && Number.isFinite(pollMs) && pollMs > 0) transport.start(() => { if (!loading.value && !busy.value) void fetchNotifications(); });
  }

  function resetNotificationState() {
    epoch++;
    fetchSequence++;
    detailSequence++;
    transport.stop();
    owner = '';
    api = undefined;
    pending = undefined;
    notifications.value = [];
    recentNotifications.value = [];
    Object.assign(summary, { totalCount: 0, unreadCount: 0, readCount: 0 });
    Object.assign(pagination, { page: 1, pageSize: 10, total: 0 });
    Object.assign(filters, { type: '', read: 'all', keyword: '' });
    selectedIds.value = [];
    selectionMode.value = false;
    initialized.value = loading.value = busy.value = detailOpen.value = detailLoading.value = false;
    error.value = actionError.value = notice.value = detailError.value = '';
    detail.value = null;
  }

  async function mutate(operation: (client: NotificationApi) => Promise<void>, message: string): Promise<boolean> {
    if (!api || busy.value) return false;
    const client = api;
    const scope = epoch;
    busy.value = true;
    actionError.value = notice.value = '';
    // Invalidate any snapshot started before this write. State changes only after API success.
    fetchSequence++;
    pending = undefined;
    try {
      await operation(client);
      if (scope !== epoch) return false;
      await fetchNotifications(true);
      if (scope !== epoch) return false;
      notice.value = `${notificationDemoMode ? '演示：' : ''}${message}${error.value ? '；列表同步失败，请刷新重试。' : ''}`;
      return true;
    } catch (cause) {
      if (scope === epoch) {
        actionError.value = cause instanceof Error ? cause.message : '操作失败，请重试。';
        // No optimistic changes to roll back; reconcile a potentially ambiguous network result.
        await fetchNotifications(true);
      }
      return false;
    } finally {
      if (scope === epoch) busy.value = false;
    }
  }

  async function markAsRead(id: string) {
    const ok = await mutate(client => client.markRead(id, true), '已标记为已读');
    if (ok && detail.value?.id === id) { detail.value.read = true; detail.value.readAt = new Date().toISOString(); }
    return ok;
  }
  async function markAsUnread(id: string) {
    const ok = await mutate(client => client.markRead(id, false), '已标记为未读');
    if (ok && detail.value?.id === id) { detail.value.read = false; detail.value.readAt = undefined; }
    return ok;
  }
  async function markAllAsRead() {
    const ok = await mutate(client => client.markAllRead(), '全部消息已标记为已读');
    if (ok && detail.value) { detail.value.read = true; detail.value.readAt = new Date().toISOString(); }
    return ok;
  }
  async function deleteNotification(id: string) {
    const ok = await mutate(client => client.remove(id), '消息已删除');
    if (ok && detail.value?.id === id) closeDetail();
    return ok;
  }
  async function batchMarkAsRead() {
    const ids = [...selectedIds.value];
    if (!ids.length) return false;
    const ok = await mutate(client => client.batchRead(ids), `${ids.length} 条消息已标记为已读`);
    if (ok) {
      selectedIds.value = [];
      if (detail.value && ids.includes(detail.value.id)) { detail.value.read = true; detail.value.readAt = new Date().toISOString(); }
    }
    return ok;
  }
  async function batchDeleteNotifications() {
    const ids = [...selectedIds.value];
    if (!ids.length) return false;
    const ok = await mutate(client => client.batchDelete(ids), `${ids.length} 条消息已删除`);
    if (ok) { selectedIds.value = []; if (detail.value && ids.includes(detail.value.id)) closeDetail(); }
    return ok;
  }

  async function setFilters(patch: Partial<NotificationFilters>) {
    Object.assign(filters, patch);
    pagination.page = 1;
    selectedIds.value = [];
    await fetchNotifications();
  }
  function clearFilters() { return setFilters({ type: '', read: 'all', keyword: '' }); }
  async function setPage(page: number) {
    pagination.page = Math.min(totalPages.value, Math.max(1, page));
    selectedIds.value = [];
    await fetchNotifications();
  }
  function toggleSelection(id: string) {
    selectedIds.value = selectedIds.value.includes(id) ? selectedIds.value.filter(value => value !== id) : [...selectedIds.value, id];
  }
  function exitSelection() { selectionMode.value = false; selectedIds.value = []; }

  async function openDetail(id: string) {
    if (!api || busy.value) return;
    const client = api;
    const scope = epoch;
    const sequence = ++detailSequence;
    detailOpen.value = detailLoading.value = true;
    detail.value = null;
    detailError.value = '';
    try {
      const item = await client.detail(id);
      if (scope !== epoch || sequence !== detailSequence) return;
      detail.value = item;
      if (!item.read) await markAsRead(id);
    } catch (cause) {
      if (scope === epoch && sequence === detailSequence) detailError.value = cause instanceof Error ? cause.message : '详情加载失败。';
    } finally {
      if (scope === epoch && sequence === detailSequence) detailLoading.value = false;
    }
  }
  function closeDetail() { detailSequence++; detailOpen.value = detailLoading.value = false; detail.value = null; }

  // Reconcile the full summary so readCount and totalCount cannot drift from the badge.
  function fetchUnreadCount() { return fetchNotifications(); }
  function refreshNotifications() { return fetchNotifications(true); }

  return { notifications, recentNotifications, unreadCount, readCount, totalCount, loading, initialized, busy, error, actionError, notice, pagination, filters, selectedIds, selectionMode, totalPages, detail, detailOpen, detailLoading, detailError, demoMode: notificationDemoMode, initialize, resetNotificationState, fetchNotifications, fetchUnreadCount, refreshNotifications, markAsRead, markAsUnread, markAllAsRead, deleteNotification, batchMarkAsRead, batchDeleteNotifications, setFilters, clearFilters, setPage, toggleSelection, exitSelection, openDetail, closeDetail };
});
