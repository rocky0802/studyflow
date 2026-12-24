import assert from 'node:assert/strict';
import { test } from 'node:test';
import { build } from 'esbuild';

async function compile(mode) {
  const output = await build({
    stdin: { contents: `export { useNotificationStore } from './src/modules/notification/stores/notification.store.ts';
      export { createNotificationApi } from './src/modules/notification/api/notification.api.ts';
      export { safeNotificationUrl, dateGroup, badgeCount } from './src/modules/notification/utils/notification.utils.ts';
      export { createPinia, setActivePinia } from 'pinia';`, resolveDir: process.cwd() },
    bundle: true, write: false, platform: 'node', format: 'esm', mainFields: ['module', 'main'],
    alias: { '@': `${process.cwd()}/src` },
    define: { 'import.meta.env': JSON.stringify({ VITE_NOTIFICATION_MODE: mode, VITE_API_BASE_URL: '/api' }) }
  });
  return import(`data:text/javascript;base64,${Buffer.from(output.outputFiles[0].text).toString('base64')}`);
}
const demo = await compile('demo');
const real = await compile('api');
function storeFor(module) { module.setActivePinia(module.createPinia()); return module.useNotificationStore(); }

test('demo searches full content before paginating and adapters are isolated', async () => {
  const a = demo.createNotificationApi('user-a');
  const b = demo.createNotificationApi('user-b');
  const initial = await a.summary();
  const secondPage = await a.list({ page: 2, pageSize: 10 });
  assert.equal(secondPage.items.length, 4);
  const search = await a.list({ page: 1, pageSize: 10, keyword: '向量化', type: 'knowledge' });
  assert.equal(search.total, 1);
  assert.ok(search.items[0].content.includes('向量化'));
  await a.markAllRead();
  assert.equal((await a.summary()).unreadCount, 0);
  assert.equal((await b.summary()).unreadCount, initial.unreadCount);
  const ids = secondPage.items.map(item => item.id);
  await a.batchDelete(ids);
  assert.equal((await a.summary()).totalCount, initial.totalCount - ids.length);
  assert.equal((await b.summary()).totalCount, initial.totalCount);
  assert.ok(secondPage.items.every(item => /Z$|[+-]\d\d:\d\d$/.test(item.createdAt)));
});

test('store synchronizes list, preview, detail, summary and selection after actions', async () => {
  const store = storeFor(demo);
  await Promise.all([store.initialize('one'), store.initialize('one'), store.initialize('one')]);
  assert.equal(store.totalCount, 14);
  assert.equal(store.unreadCount + store.readCount, store.totalCount);
  const id = store.notifications[0].id;
  await store.openDetail(id);
  assert.equal(store.detail.read, true);
  assert.equal(store.notifications.find(item => item.id === id).read, true);
  assert.equal(store.recentNotifications.find(item => item.id === id).read, true);
  assert.equal(store.unreadCount, 5);
  await store.markAsUnread(id);
  assert.equal(store.detail.read, false);
  assert.equal(store.unreadCount, 6);
  store.selectionMode = true;
  store.selectedIds = [id, store.notifications[1].id];
  await store.batchMarkAsRead();
  assert.equal(store.unreadCount, 4);
  assert.equal(store.detail.read, true);
  assert.deepEqual([...store.selectedIds], []);
  store.selectedIds = [id, store.notifications[1].id];
  await store.batchDeleteNotifications();
  assert.equal(store.totalCount, 12);
  assert.equal(store.detailOpen, false);
  await store.setPage(2);
  await store.setFilters({ read: 'unread' });
  assert.equal(store.pagination.page, 1);
  assert.ok(store.notifications.every(item => !item.read));
  await store.markAllAsRead();
  assert.equal(store.notifications.length, 0);
  assert.equal(store.unreadCount, 0);
  store.resetNotificationState();
  assert.equal(store.totalCount, 0);
  assert.equal(store.initialized, false);
  await store.initialize('another-user');
  assert.equal(store.totalCount, 14);
  assert.equal(store.unreadCount, 6);
  store.resetNotificationState();
});

test('deleting the only result on the final page returns to the preceding page', async () => {
  const store = storeFor(demo);
  await store.initialize('paging');
  await store.setPage(2);
  store.selectedIds = store.notifications.map(item => item.id);
  await store.batchDeleteNotifications();
  assert.equal(store.pagination.page, 1);
  assert.equal(store.pagination.total, 10);
  assert.equal(store.notifications.length, 10);
  store.resetNotificationState();
});

const record = { id: 'server-1', type: 'study', level: 'info', title: 'Server record', content: 'Full server content', read: false, createdAt: new Date().toISOString() };
function response(data, status = 200) { return { ok: status < 400, status, json: async () => ({ code: status < 400 ? '0000' : String(status), data, message: status < 400 ? '' : '服务暂不可用' }) }; }
function serverReply(url) {
  if (url.endsWith('/summary')) return response({ totalCount: 1, unreadCount: 1, readCount: 0 });
  if (url.includes('/server-1')) return response(record);
  return response({ items: [record], total: 1 });
}

test('API contract keeps one /api prefix and sends auth, query, timeout and batch body', async () => {
  const original = globalThis.fetch;
  const calls = [];
  globalThis.fetch = async (url, options) => { calls.push({ url, options }); return serverReply(url); };
  try {
    const api = real.createNotificationApi('test-session');
    await api.list({ page: 3, pageSize: 10, read: false, keyword: '全文 内容', type: 'model' });
    const parsed = new URL(calls[0].url, 'http://local.test');
    assert.equal(parsed.pathname, '/api/notifications');
    assert.equal(parsed.searchParams.get('page'), '3');
    assert.equal(parsed.searchParams.get('read'), 'false');
    assert.equal(parsed.searchParams.get('keyword'), '全文 内容');
    assert.equal(calls[0].options.headers.Authorization, 'Bearer test-session');
    assert.ok(calls[0].options.signal instanceof AbortSignal);
    await api.markRead('server-1', false);
    assert.equal(calls.at(-1).url, '/api/notifications/server-1/unread');
    assert.equal(calls.at(-1).options.method, 'PATCH');
    await api.batchDelete(['server-1']);
    assert.equal(calls.at(-1).options.method, 'POST');
    assert.deepEqual(JSON.parse(calls.at(-1).options.body), { ids: ['server-1'] });
  } finally { globalThis.fetch = original; }
});

test('concurrent initialization coalesces requests and failed writes preserve state with retry', async () => {
  const original = globalThis.fetch;
  const calls = [];
  let failing = false;
  globalThis.fetch = async (url, options) => {
    calls.push({ url, options });
    if (failing) return response(null, 503);
    return serverReply(url);
  };
  const store = storeFor(real);
  try {
    await Promise.all([store.initialize('session-a'), store.initialize('session-a'), store.initialize('session-a')]);
    assert.equal(calls.length, 3, 'one page, one summary, one independent recent preview');
    failing = true;
    assert.equal(await store.markAsRead('server-1'), false);
    assert.equal(store.notifications[0].read, false);
    assert.equal(store.unreadCount, 1);
    assert.match(store.actionError, /服务暂不可用/);
    assert.match(store.error, /服务暂不可用/);
    assert.equal(store.busy, false);
    assert.equal(store.loading, false);
    failing = false;
    await store.refreshNotifications();
    assert.equal(store.error, '');
    assert.equal(store.notifications.length, 1);
  } finally { store.resetNotificationState(); globalThis.fetch = original; }
});

test('a slower old search cannot replace the latest filter results', async () => {
  const original = globalThis.fetch;
  let release;
  const slow = new Promise(resolve => { release = resolve; });
  globalThis.fetch = async url => {
    if (url.includes('keyword=slow')) { await slow; return response({ items: [{ ...record, id: 'old-result' }], total: 1 }); }
    return serverReply(url);
  };
  const store = storeFor(real);
  try {
    await store.initialize('search');
    const oldRequest = store.setFilters({ keyword: 'slow' });
    await store.setFilters({ keyword: 'fast' });
    release();
    await oldRequest;
    assert.equal(store.filters.keyword, 'fast');
    assert.equal(store.notifications[0].id, 'server-1');
    assert.equal(store.loading, false);
  } finally { store.resetNotificationState(); globalThis.fetch = original; }
});

test('logout invalidates in-flight data and a new user gets a fresh session', async () => {
  const original = globalThis.fetch;
  let release;
  const gate = new Promise(resolve => { release = resolve; });
  globalThis.fetch = async (url, options) => {
    if (options.headers.Authorization === 'Bearer old-user') {
      await gate;
      if (url.endsWith('/summary')) return response({ totalCount: 99, unreadCount: 99, readCount: 0 });
      return response({ items: [{ ...record, id: 'old-private-record' }], total: 99 });
    }
    return serverReply(url);
  };
  const store = storeFor(real);
  try {
    const oldRequest = store.initialize('old-user');
    store.resetNotificationState();
    assert.equal(store.totalCount, 0);
    await store.initialize('new-user');
    release();
    await oldRequest;
    assert.equal(store.totalCount, 1);
    assert.equal(store.notifications[0].id, 'server-1');
    store.resetNotificationState();
    assert.deepEqual([...store.recentNotifications], []);
    assert.equal(store.detailOpen, false);
  } finally { release(); store.resetNotificationState(); globalThis.fetch = original; }
});

test('business navigation permits known routes and rejects external or disguised URLs', () => {
  for (const value of ['/knowledge', '/recording', '/scheduler', '/providers', '/settings?section=notifications']) assert.equal(demo.safeNotificationUrl(value), value);
  for (const value of ['https://evil.test', '//evil.test', '/unknown', '/knowledge?redirect=//evil.test', '/knowledge#', '/knowledge?', '/%6bnowledge', '/knowledge\\evil', 'javascript:alert(1)', '/knowledge#x?redirect=y']) assert.equal(demo.safeNotificationUrl(value), undefined, value);
  assert.equal(demo.badgeCount(100), '99+');
  assert.equal(demo.badgeCount(0), '0');
  const now = new Date(2026, 11, 22, 12);
  assert.equal(demo.dateGroup(new Date(2026, 11, 22, 1).toISOString(), now), '今天');
  assert.equal(demo.dateGroup(new Date(2026, 11, 21, 23).toISOString(), now), '昨天');
  assert.equal(demo.dateGroup(new Date(2026, 11, 18).toISOString(), now), '最近七天');
  assert.equal(demo.dateGroup(new Date(2026, 11, 1).toISOString(), now), '更早');
});
