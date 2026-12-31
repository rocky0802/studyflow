import { computed, reactive, ref } from 'vue';
import { defineStore } from 'pinia';
import { storageKeys } from '@/shared/constants/storageKeys';
import { notificationRequest as apiRequest, checkTransport } from '../api/transport';
import { createNotificationApi } from '../api/notification.api';
import { connectNotifications, onlineAlerts, type Connection } from '../services/notification-stream';
import type { Preferences, Channels } from '../types/notification.types';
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
  const filters = reactive<NotificationFilters>({ type: '', level:'', read: 'all', keyword: '' });
  const pagination = reactive({ page: 1, pageSize: 10, total: 0 });
  const totalPages = computed(() => Math.max(1, Math.ceil(pagination.total / pagination.pageSize)));
  const unreadCount = computed(() => summary.unreadCount);
  const readCount = computed(() => summary.readCount);
  const totalCount = computed(() => summary.totalCount);
  let owner = '';
  let rejectedToken = '';
  let api: NotificationApi | undefined;
  let epoch = 0;
  let fetchSequence = 0;
  let detailSequence = 0;
  let pending: { key: string; promise: Promise<void> } | undefined;
  const preferences=ref<Preferences|null>(null), channels=ref<Channels|null>(null);
  const settingsLoading = ref(false);
  const connection=ref<Connection>('closed'), saving=ref(false), settingsError=ref(''), channelError=ref('');
  const timezone=computed(()=>preferences.value?.timezone || 'Asia/Shanghai');
  let stream: ReturnType<typeof connectNotifications> | undefined, alerts: ReturnType<typeof onlineAlerts> | undefined;
  let resync: ReturnType<typeof setTimeout> | undefined;
  let settingsRequest: Promise<void> | undefined;
  let refreshPending = false;
  let settingsOwner = '';
  let settingsEpoch = 0;

  function resetPreferences(token = '') {
    settingsEpoch++;
    settingsOwner = token;
    settingsRequest = undefined;
    settingsLoading.value = saving.value = refreshPending = false;
    preferences.value = channels.value = null;
    settingsError.value = channelError.value = '';
  }

  function openPreferences() {
    const token = localStorage.getItem(storageKeys.accessToken) || '';
    if (owner && token !== owner) resetInbox();
    if (token !== settingsOwner) resetPreferences(token);
    if (!token) {
      settingsError.value = '登录状态已失效，请重新登录。';
      return;
    }
    return loadPreferences();
  }

  function checkPreferences(value: Preferences) {
    if (typeof value?.inApp !== 'boolean' || !value.events || !value.labels) {
      throw new Error('通知设置数据不完整，请重新加载。');
    }
    return value;
  }

  async function readPreferences(token: string) {
    return checkPreferences(await apiRequest<Preferences>('/notification-preferences', { signal: AbortSignal.timeout(8000) }, token));
  }

  function loadPreferences(): Promise<void> {
    if (!settingsOwner || saving.value) return Promise.resolve();
    if (settingsRequest) return settingsRequest;
    settingsLoading.value = true;
    settingsError.value = '';
    const request = readPreferences(settingsOwner)
      .then(result => {
        if (settingsRequest === request) preferences.value = result;
      })
      .catch(e => {
        if (settingsRequest !== request) return;
        if (e?.status === 401 || e?.status === 403) {
          preferences.value = channels.value = null;
          settingsEpoch++;
        }
        settingsError.value = (e instanceof Error && e.message) || '通知设置读取失败，请重试。';
        console.error('[通知设置] GET /notification-preferences', settingsError.value);
      })
      .finally(() => {
        if (settingsRequest === request) finishSettingsRequest();
      });
    settingsRequest = request;
    return request;
  }

  function finishSettingsRequest() {
    settingsRequest = undefined;
    settingsLoading.value = false;
    if (refreshPending) {
      refreshPending = false;
      void loadPreferences();
    }
  }

  async function loadChannels() {
    if(!settingsOwner) return;
    const scope=settingsEpoch;channelError.value='';
    try {
      const result=await apiRequest<Channels>('/notification-channels/status',{signal:AbortSignal.timeout(8000)},settingsOwner);
      if(!Array.isArray(result?.accounts)||!Array.isArray(result.bots)) throw new Error('通知渠道数据不完整，请重试。');
      if(scope===settingsEpoch) channels.value=result;
    } catch(e) { if(scope===settingsEpoch) channelError.value=(e as Error).message; }
  }
  async function savePreferences(patch?:Partial<Preferences>) {
    if(!settingsOwner||saving.value) return;
    const scope=settingsEpoch; settingsRequest=undefined; settingsLoading.value=false; saving.value=true;settingsError.value='';
    try {
      const saved=await apiRequest<Preferences>(patch?'/notification-preferences':'/notification-preferences/reset',
        patch?{method:'PUT',body:JSON.stringify(patch)}:{method:'POST'},settingsOwner);
      if(scope!==settingsEpoch) return;
      preferences.value=checkPreferences(saved);notice.value=patch?'通知设置已保存':'已恢复默认通知设置';
    } catch(e) { if(scope===settingsEpoch) settingsError.value=(e as Error).message; }
    finally {
      if(scope===settingsEpoch) {
        saving.value=false;
        finishSettingsRequest();
      }
    }
  }
  function syncSoon() {
    clearTimeout(resync);
    resync=setTimeout(()=>{ if(busy.value) syncSoon();else void fetchNotifications(true); },180);
  }

  function query(): NotificationQuery {
    return { page: pagination.page, pageSize: pagination.pageSize, type: filters.type, level:filters.level, keyword: filters.keyword, read: filters.read === 'all' ? undefined : filters.read === 'read' };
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
    if (!token) { rejectedToken = ''; resetNotificationState(); return; }
    if (owner !== token) {
      resetInbox();
      if (settingsOwner !== token) resetPreferences(token);
      try { checkTransport(); } catch(e) { error.value=settingsError.value=(e as Error).message;return; }
      if (token === rejectedToken) {
        error.value='通知连接未通过身份验证，请重新登录。';
        void loadPreferences();
        return;
      }
      rejectedToken = '';
      owner = token;
      api = createNotificationApi(token);
      if(typeof document!=='undefined') {
        void loadPreferences();
        alerts=onlineAlerts(()=>preferences.value);
        let connected = false;
        stream=connectNotifications(token,(name,data)=>{
          if(owner!==token) return;
          if(name==='notification.created') alerts?.alert(data);
          // Share the initial read, but reconcile changes received during a read or save.
          if (name === 'notification.preferences' || (name === 'ready' && connected)) {
            if (settingsRequest || saving.value) refreshPending = true;
            else void loadPreferences();
          }
          if (name === 'ready') connected = true;
          if(name==='notification.deleted'&&detailOpen.value) closeDetail();
          syncSoon();
        },state=>{
          if(owner!==token) return;
          connection.value=state;
          if(state==='closed') {
            rejectedToken=token;
            resetInbox();
            // The stream can be blocked independently. Verify access with the settings API.
            if (settingsOwner === token) void loadPreferences();
            error.value='通知连接未通过身份验证，请重新登录。';
          }
        });
      }
    }
    if (!initialized.value) await fetchNotifications();
  }

  function resetNotificationState() {
    resetPreferences();
    resetInbox();
  }

  function resetInbox() {
    epoch++;
    fetchSequence++;
    detailSequence++;
    stream?.stop();stream=undefined;alerts?.close();alerts=undefined;clearTimeout(resync);
    connection.value='closed';
    owner = '';
    api = undefined;
    pending = undefined;
    notifications.value = [];
    recentNotifications.value = [];
    Object.assign(summary, { totalCount: 0, unreadCount: 0, readCount: 0 });
    Object.assign(pagination, { page: 1, pageSize: 10, total: 0 });
    Object.assign(filters, { type: '',level:'', read: 'all', keyword: '' });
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
      notice.value = `${message}${error.value ? '；列表同步失败，请刷新重试。' : ''}`;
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

  function syncReadDetail() {
    const item = detail.value;
    if (!item) return;
    item.read = true;
    item.readAt = notifications.value.find(n => n.id === item.id)?.readAt
      ?? recentNotifications.value.find(n => n.id === item.id)?.readAt;
  }
  async function markAsRead(id: string) {
    const ok = await mutate(client => client.markRead(id, true), '已标记为已读');
    if (ok && detail.value?.id === id) syncReadDetail();
    return ok;
  }
  async function markAsUnread(id: string) {
    const ok = await mutate(client => client.markRead(id, false), '已标记为未读');
    if (ok && detail.value?.id === id) { detail.value.read = false; detail.value.readAt = undefined; }
    return ok;
  }
  async function markAllAsRead() {
    const ok = await mutate(client => client.markAllRead(), '全部消息已标记为已读');
    if (ok) syncReadDetail();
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
      if (detail.value && ids.includes(detail.value.id)) syncReadDetail();
    }
    return ok;
  }
  async function batchMarkAsUnread() {
    const ids=[...selectedIds.value];
    if(ids.length && await mutate(client=>client.batchUnread(ids),'所选消息已标记为未读')) {
      selectedIds.value=[];
      if (detail.value && ids.includes(detail.value.id)) { detail.value.read = false; detail.value.readAt = undefined; }
    }
  }
  async function clearMessages(all:boolean) {
    if(await mutate(client=>client.clear(all),all?'已删除全部消息':'已删除已读消息')) { exitSelection();closeDetail(); }
  }
  async function batchDeleteNotifications(ids = [...selectedIds.value]) {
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
  function clearFilters() { return setFilters({ type: '', level:'',read: 'all', keyword: '' }); }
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
  function refreshNotifications() { stream?.wake(); return fetchNotifications(true); }

  return { preferences,channels,connection,saving,settingsLoading,settingsError,channelError,timezone,openPreferences,loadPreferences,loadChannels,savePreferences,batchMarkAsUnread,clearMessages,
    notifications, recentNotifications, unreadCount, readCount, totalCount, loading, initialized, busy, error, actionError, notice, pagination, filters, selectedIds, selectionMode, totalPages, detail, detailOpen, detailLoading, detailError, initialize, resetNotificationState, fetchNotifications, fetchUnreadCount, refreshNotifications, markAsRead, markAsUnread, markAllAsRead, deleteNotification, batchMarkAsRead, batchDeleteNotifications, setFilters, clearFilters, setPage, toggleSelection, exitSelection, openDetail, closeDetail };
});
