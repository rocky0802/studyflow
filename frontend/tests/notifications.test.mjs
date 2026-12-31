import assert from 'node:assert/strict';
import { test } from 'node:test';
import { build } from 'esbuild';
import { JSDOM } from 'jsdom';

const browser = new JSDOM('<!doctype html><html><body></body></html>', { url: 'http://localhost/' });
globalThis.window = browser.window;
globalThis.document = browser.window.document;
globalThis.isSecureContext = true;

async function compile(mode) {
  const output = await build({
    stdin: { contents: `export { useNotificationStore } from './src/modules/notification/stores/notification.store.ts';
      export { createNotificationApi } from './src/modules/notification/api/notification.api.ts';
      export { safeNotificationUrl, dateGroup, badgeCount } from './src/modules/notification/utils/notification.utils.ts';
      export { connectNotifications, permission, quietNow, onlineAlerts } from './src/modules/notification/services/notification-stream.ts';
      export { allowedOrigin } from './src/modules/notification/api/transport.ts';
      export { createPinia, setActivePinia } from 'pinia';`, resolveDir: process.cwd() },
    bundle: true, write: false, platform: 'node', format: 'esm', mainFields: ['module', 'main'],
    alias: { '@': `${process.cwd()}/src` },
    plugins: mode==='demo'?[{name:'test-fixture',setup(builder){builder.onResolve({filter:/\/notification\.api(\.ts)?$/},()=>({path:`${process.cwd()}/tests/fixtures/notification.mock.ts`}))}}]:[],
    define: { 'import.meta.env': JSON.stringify({ VITE_API_BASE_URL: '/api' }) }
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
const settings = { inApp: true, quiet: false, events: {}, labels: {}, timezone: 'Asia/Shanghai' };
function response(data, status = 200) { return { ok: status < 400, status, json: async () => ({ code: status < 400 ? '0000' : String(status), data, message: status < 400 ? '' : '服务暂不可用' }) }; }
function serverReply(url) {
  if (url.endsWith('/notification-preferences')) return response(settings);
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
    assert.equal(calls.filter(call => !call.url.endsWith('/stream') && !call.url.endsWith('/notification-preferences')).length, 3,
      'one page, one summary, one independent recent preview');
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

test('settings share the initial request with SSE and reconcile an intervening change once', async t => {
  const store = storeFor(real);
  t.after(() => store.resetNotificationState());
  let emit, release, reads = 0;
  const gate = new Promise(resolve => { release = resolve; });
  t.mock.method(globalThis, 'fetch', async (url, {signal}) => {
    if (url.endsWith('/stream')) return new Response(new ReadableStream({
      start(controller) {
        emit = event => controller.enqueue(new TextEncoder().encode(`event: ${event}\ndata: {}\n\n`));
        signal.addEventListener('abort', () => controller.close(), {once:true});
        emit('ready');
      }
    }), {headers:{'content-type':'text/event-stream'}});
    if (url.endsWith('/notification-preferences')) {
      if (++reads === 1) { await gate; return response(settings); }
      return response({...settings, quiet:true});
    }
    return serverReply(url);
  });
  await store.initialize('session');
  const pending = store.loadPreferences();
  assert.equal(store.settingsLoading, true);
  assert.equal(store.connection, 'online');
  emit('notification.preferences');
  emit('notification.preferences');
  await new Promise(resolve => setImmediate(resolve));
  assert.equal(reads, 1);
  release();
  await pending;
  await new Promise(resolve => setImmediate(resolve));
  assert.equal(reads, 2);
  assert.equal(store.preferences.quiet, true);
  assert.equal(store.settingsLoading, false);
});

test('stalled settings requests time out, allow retry and ignore stale account responses', async t => {
  const store = storeFor(real);
  t.after(() => store.resetNotificationState());
  const timeout = new AbortController();
  const originalTimeout = AbortSignal.timeout;
  t.mock.method(AbortSignal, 'timeout', ms => ms === 8000 ? timeout.signal : originalTimeout(ms));
  let release, reads = 0;
  t.mock.method(globalThis, 'fetch', async (url, {signal}) => {
    if (url.endsWith('/notification-preferences')) {
      if (++reads === 1) return new Promise((_, reject) => signal.addEventListener('abort', () => reject(signal.reason)));
      if (reads === 2) return new Promise(resolve => { release = () => resolve(response({...settings, quiet:true})); });
    }
    return serverReply(url);
  });
  await store.initialize('old-user');
  const first = store.loadPreferences();
  timeout.abort(new DOMException('Timed out','TimeoutError'));
  await first;
  assert.match(store.settingsError, /超时/);
  assert.equal(store.settingsLoading, false);
  const retry = store.loadPreferences();
  assert.equal(store.settingsError, '');
  await store.initialize('new-user');
  await store.loadPreferences();
  release();
  await retry;
  assert.equal(store.preferences.quiet, false);
  assert.equal(store.settingsLoading, false);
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
  const now = new Date('2026-12-22T04:00:00Z');
  assert.equal(real.dateGroup('2026-12-21T16:00:00Z', now), '今天');
  assert.equal(real.dateGroup('2026-12-21T15:59:59Z', now), '昨天');
  assert.equal(real.dateGroup('2026-12-18T00:00:00Z', now), '2026-12-18');
  assert.equal(real.dateGroup('2026-12-01T00:00:00Z', now), '2026-12-01');
  assert.equal(real.dateGroup('2026-12-21 23:59:59', now), '昨天');
  assert.equal(real.dateGroup('2026-12-23T00:00:00+08:00', now), '2026-12-23');
  assert.equal(real.safeNotificationUrl('/knowledge/valid-id'),'/knowledge/valid-id');
  assert.equal(real.safeNotificationUrl('/chat?conversation=../profile'),undefined);
});

test('transport allows local and private network HTTP, not public HTTP',()=>{
  for(const origin of ['http://127.0.0.1','http://localhost','http://192.168.1.10','http://172.31.128.2','https://example.org']) assert.ok(real.allowedOrigin(new URL(origin)));
  for(const origin of ['http://192.169.0.1','http://172.32.1.2','http://example.org','http://10.example.org']) assert.ok(!real.allowedOrigin(new URL(origin)));
});
test('desktop permission is local, insecure and denied contexts stay silent, duplicate events never replay', t=>{
  const calls=[];
  globalThis.document=new EventTarget();globalThis.isSecureContext=false;
  globalThis.Notification=class {static permission='denied';constructor(title,params){calls.push([title,params]);}};
  const prefs={quiet:false,browser:true,start:'22:00',end:'08:00',timezone:'Asia/Shanghai'};
  const alerts=real.onlineAlerts(()=>prefs);
  t.after(()=>{ alerts.close();delete globalThis.document;delete globalThis.isSecureContext;delete globalThis.Notification; });
  assert.equal(real.permission(),'insecure');alerts.alert({id:'1',browser:true});
  globalThis.isSecureContext=true;assert.equal(real.permission(),'denied');alerts.alert({id:'2',browser:true});
  assert.equal(calls.length,0);
  Notification.permission='granted';alerts.alert({id:'3',browser:true});alerts.alert({id:'3',browser:true});
  assert.equal(calls.length,1);
  prefs.quiet=true;
  assert.equal(real.quietNow(prefs,new Date('2026-12-20T14:00:00Z')),true);
  assert.equal(real.quietNow(prefs,new Date('2026-12-20T23:59:00Z')),true);
  assert.equal(real.quietNow(prefs,new Date('2026-12-21T00:00:00Z')),false);
});

test('SSE pauses after bounded jittered retries, wakes once and stops on 401', async t => {
  t.mock.timers.enable({ apis: ['setTimeout', 'setInterval'] });
  t.mock.method(Math, 'random', () => 0);
  const changes = [], states = [];
  let requests = 0;
  t.mock.method(globalThis, 'fetch', async () => {
    requests++;
    if (requests <= 6) return new Response(null, { status: 429 });
    if (requests === 7) return new Response('event: ready\n\n', { headers: { 'content-type': 'text/event-stream' } });
    return new Response(null, { status: 401 });
  });
  const advance = async ms => {
    t.mock.timers.tick(ms);
    await new Promise(resolve => setImmediate(resolve));
  };
  const connection = real.connectNotifications('session', name => changes.push(name), state => states.push(state));
  t.after(connection.stop);
  await advance(0);
  for (const delay of [1800, 3600, 7200, 14400, 27000]) {
    const before = requests;
    await advance(delay - 1); assert.equal(requests, before);
    await advance(1); assert.equal(requests, before + 1);
  }
  assert.equal(requests, 6);
  assert.equal(states.at(-1), 'paused');
  await advance(120000);
  assert.equal(requests, 6);
  window.dispatchEvent(new window.Event('online'));
  await advance(0);
  assert.equal(requests, 7);
  assert.deepEqual(changes, ['ready']);
  await advance(1800);
  assert.equal(requests, 8);
  assert.equal(states.at(-1), 'closed');
  await advance(120000);
  assert.equal(requests, 8);
});

test('SSE heartbeat extends the idle deadline and a stalled connection is replaced once', async t => {
  t.mock.timers.enable({ apis: ['setTimeout', 'setInterval'] });
  t.mock.method(Math, 'random', () => 0);
  const connections = [], changes = [], states = [];
  const bytes = new TextEncoder();
  t.mock.method(globalThis, 'fetch', async (_, { signal }) => new Response(new ReadableStream({
    start(controller) {
      connections.push({ signal, controller });
      controller.enqueue(bytes.encode('event: ready\n\n'));
      signal.addEventListener('abort', () => controller.close(), { once: true });
    }
  }), { headers: { 'content-type': 'text/event-stream' } }));
  const advance = async ms => {
    t.mock.timers.tick(ms);
    await new Promise(resolve => setImmediate(resolve));
  };
  const connection = real.connectNotifications('session', name => changes.push(name), state => states.push(state));
  t.after(connection.stop);
  await advance(0);
  await advance(50000);
  connections[0].controller.enqueue(bytes.encode(': heartbeat\n\n'));
  await advance(0);
  await advance(54999);
  assert.equal(connections[0].signal.aborted, false);
  await advance(1);
  assert.equal(connections[0].signal.aborted, true);
  assert.equal(states.at(-1), 'retrying');
  await advance(1800);
  await advance(30000);
  assert.equal(connections.length, 2);
  assert.equal(states.at(-1), 'online');
  assert.deepEqual(changes, ['ready', 'ready']);
  connection.stop();
  assert.equal(connections[1].signal.aborted, true);
});

test('authenticated SSE reconnects after EOF, re-syncs missed unread data and aborts on logout',async t=>{
  globalThis.document=new EventTarget();
  const store=storeFor(real);let connections=0,signal;
  t.after(()=>{store.resetNotificationState();delete globalThis.document;});
  t.mock.method(globalThis,'fetch',async(url,options)=>{
    if(url.endsWith('/stream')) {
      assert.equal(url,'/api/notifications/stream');assert.equal(options.headers.Authorization,'Bearer session');
      signal=options.signal;connections++;
      return new Response(new ReadableStream({start(controller){
        for(const part of ['event:re','ady\r\ndata:{}\r','\n\r\n']) controller.enqueue(new TextEncoder().encode(part));
        if(connections===1) controller.close();else signal.addEventListener('abort',()=>controller.close());
      }}),{headers:{'Content-Type':'text/event-stream'}});
    }
    if(url.endsWith('/notification-preferences')) return response(settings);
    if(connections>=2) return serverReply(url);
    return response(url.endsWith('/summary')?{totalCount:0,unreadCount:0,readCount:0}:{items:[],total:0});
  });
  await store.initialize('session');assert.equal(store.unreadCount,0);
  for(let n=0;n<80&&!store.unreadCount;n++) await new Promise(resolve=>setTimeout(resolve,50));
  assert.equal(connections,2);assert.equal(store.connection,'online');assert.equal(store.unreadCount,1);
  store.resetNotificationState();assert.equal(signal.aborted,true);assert.equal(store.unreadCount,0);
});
