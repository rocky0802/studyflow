import assert from 'node:assert/strict';
import { test } from 'node:test';
import { readFile } from 'node:fs/promises';
import { setTimeout as wait } from 'node:timers/promises';
import { build } from 'esbuild';
import { parse, compileScript } from '@vue/compiler-sfc';
import { JSDOM } from 'jsdom';

const dom = new JSDOM('<!doctype html><body><aside></aside><main class="app-main"></main></body>', { url: 'http://localhost' });
for (const name of ['window', 'document', 'HTMLElement', 'Element', 'SVGElement', 'Node', 'localStorage']) globalThis[name] = dom.window[name];
const bundle = await build({
  stdin: { contents: `export { default as Todos } from './src/modules/dashboard/components/WorkspaceTodos.vue';
    export { default as Trend } from './src/modules/dashboard/components/WorkspaceTrend.vue';
    export { useLearningSession, pendingSessionEnd, useReadingTimer, useTaskTimer } from './src/modules/dashboard/composables/useLearningSession';
    export { useRoute as testRoute } from 'vue-router';
    export { workspace } from './src/modules/dashboard/api/workspace';
    export { inspectMedia, testMedia } from './src/modules/settings/utils/browserPermissions';
    export { parseDeviceSettings } from './src/modules/settings/utils/deviceSettings';
    export { createApp, h, nextTick, reactive } from 'vue';`, resolveDir: process.cwd() },
  bundle: true, write: false, platform: 'node', format: 'esm', mainFields: ['module', 'main'],
  alias: { '@': `${process.cwd()}/src`, vue: `${process.cwd()}/node_modules/vue/dist/vue.runtime.esm-bundler.js` },
  define: { 'import.meta.env': '{}', __VUE_OPTIONS_API__: 'true', __VUE_PROD_DEVTOOLS__: 'false', __VUE_PROD_HYDRATION_MISMATCH_DETAILS__: 'false' },
  plugins: [{ name: 'workspace', setup(builder) {
    builder.onResolve({ filter: /^vue-router$/ }, () => ({ path: 'route', namespace: 'test' }));
    builder.onLoad({ filter: /.*/, namespace: 'test' }, () => ({
      contents: `import { reactive } from 'vue'; const route = reactive({ name: 'notes', fullPath: '/notes' }); export const useRoute = () => route;`,
      resolveDir: process.cwd()
    }));
    builder.onLoad({ filter: /\.vue$/ }, async ({ path }) => {
      const { descriptor } = parse(await readFile(path, 'utf8'), { filename: path });
      return { contents: compileScript(descriptor, { id: path, inlineTemplate: true }).content, loader: 'ts' };
    });
  } }]
});
const ui = await import(`data:text/javascript;base64,${Buffer.from(bundle.outputFiles[0].text).toString('base64')}`);
const response = data => Response.json({ code: 200, data });
const find = selector => document.querySelector(selector);
const flush = async () => { await wait(0); await ui.nextTick(); };
function mount(t, component, props) {
  const app = ui.createApp(component, props);
  app.mount(find('main'));
  t.after(() => app.unmount());
}
function input(selector, value) {
  const field = find(selector);
  field.value = value;
  field.dispatchEvent(new window.Event('input'));
}

test('todos serialize local wall time, re-read after overview failure and never fake a successful toggle', async t => {
  let saved, attempted, fail = true;
  const calls = [];
  t.mock.method(globalThis, 'fetch', async (url, options) => {
    if (url.startsWith('/api/workspace/reminders?')) return response([]);
    calls.push([url, options.method]);
    if (options.method === 'POST') {
      saved = { ...JSON.parse(options.body), id: 'abc', status: 'OPEN' };
      return response(saved);
    }
    if (options.method === 'PATCH') {
      attempted = JSON.parse(options.body);
      if (fail) return Response.json({ message: '保存失败' }, { status: 503 });
      saved.status = attempted.status;
      return response(saved);
    }
    return response([saved]);
  });
  mount(t, ui.Todos, { overview: { welcome: { date: '2026-03-02', timezone: 'Asia/Shanghai' }, todos: [] }, reload: async () => false });
  await flush();
  assert.match(find('main').textContent, /暂无学习计划/);
  find('.add-task').click(); await flush();
  input('[aria-label="待办标题"]', '阅读');
  input('[type="datetime-local"]', '2026-03-02T00:05');
  find('form').dispatchEvent(new window.Event('submit')); await flush();
  assert.equal(saved.scheduledAt, '2026-03-01T16:05:00.000Z');
  assert.deepEqual(calls[0], ['/api/workspace/todos', 'POST']);
  assert.match(calls[1][0], /^\/api\/workspace\/todos\?date=2026-03-02&overdue=false/);
  assert.match(find('.task-copy').textContent, /阅读.*00:05/);
  find('[role=checkbox]').click(); await flush();
  assert.deepEqual(calls[2], ['/api/workspace/todos/abc/status', 'PATCH']);
  assert.deepEqual(attempted, { status: 'COMPLETED' });
  assert.match(find('[role=alert]').textContent, /保存失败/);
  assert.equal(find('[role=checkbox]').getAttribute('aria-checked'), 'false');
  fail = false;
  find('[role=checkbox]').click(); await flush();
  assert.equal(find('[role=checkbox]').getAttribute('aria-checked'), 'true');
});

test('scheduled reminders render without manual todos and a stale date response cannot overwrite overdue mode', async t => {
  const row = { taskId: 'weekly', title: '复习英语', scheduledAt: '2026-03-01T16:05:00Z' };
  let open, resolveLater;
  t.mock.method(globalThis, 'fetch', async url => {
    if (url === '/api/workspace/reminders?date=2026-03-02') return response([row]);
    if (url === '/api/workspace/reminders?date=2026-03-03') return new Promise(resolve => { resolveLater = resolve; });
    return response([]);
  });
  mount(t, ui.Todos, { overview: { welcome: { date: '2026-03-02', timezone: 'Asia/Shanghai' }, todos: [] },
    onOpenReminder: id => { open = id; }, reload: async () => false });
  await flush();
  assert.match(find('.task-copy').textContent, /复习英语.*00:05 · 定时提醒/);
  assert.doesNotMatch(find('main').textContent, /暂无学习计划/);
  assert.equal(find('[role=checkbox]'), null);
  find('.task-copy').click();
  assert.equal(open, 'weekly');
  input('[type=date]', '2026-03-03');
  find('[type=date]').dispatchEvent(new window.Event('change'));
  await flush();
  assert.equal(find('.task-row'), null);
  find('.panel-heading button').click(); await flush();
  resolveLater(response([row])); await flush();
  assert.equal(find('.task-row'), null);
  assert.match(find('main').textContent, /暂无逾期待办/);
});

test('reminder failure is retryable without losing manual todos', async t => {
  let fail = true;
  t.mock.method(globalThis, 'fetch', async () => fail ? Response.json({ message: '不可用' }, { status: 503 }) : response([]));
  const task = { id: 'a', title: '阅读', scheduledAt: '2026-03-02T03:00:00Z', priority: 'NORMAL', status: 'OPEN' };
  mount(t, ui.Todos, { overview: { welcome: { date: '2026-03-02', timezone: 'Asia/Shanghai' }, todos: [task] }, reload: async () => false });
  await flush();
  assert.match(find('[role=alert]').textContent, /定时提醒加载失败/);
  assert.equal(find('[role=checkbox]').getAttribute('aria-label'), '阅读');
  fail = false;
  find('[role=alert] button').click(); await flush();
  assert.equal(find('[role=alert]'), null);
  assert.match(find('.task-copy').textContent, /阅读/);
});

test('changing a task status keeps unsaved edits local', async t => {
  const task = { id: 'a', title: '阅读', description: '', scheduledAt: '2026-03-02T03:00:00Z', priority: 'NORMAL', status: 'OPEN' };
  const writes = [];
  t.mock.method(globalThis, 'fetch', async (url, options) => {
    if (url.startsWith('/api/workspace/reminders?')) return response([]);
    if (options.method === 'PATCH') {
      const body = JSON.parse(options.body);
      writes.push([url, body]);
      task.status = body.status;
      return response(task);
    }
    return response([task]);
  });
  mount(t, ui.Todos, { overview: { welcome: { date: '2026-03-02', timezone: 'Asia/Shanghai' }, todos: [{ ...task }] }, reload: async () => false });
  await flush();
  find('.task-copy').click(); await flush();
  input('[aria-label="待办标题"]', '还没保存的标题');
  input('[aria-label="任务说明"]', '还没保存的说明');
  [...find('form').querySelectorAll('button')].find(button => button.textContent === '开始任务').click();
  await flush();
  assert.deepEqual(writes, [['/api/workspace/todos/a/status', { status: 'IN_PROGRESS' }]]);
  assert.match(find('form').textContent, /进行中/);
  assert.equal(find('[aria-label="待办标题"]').value, '还没保存的标题');
  assert.equal(find('[aria-label="任务说明"]').value, '还没保存的说明');
});

test('media authorization probes the requested device and releases all tracks', async t => {
  const descriptors = ['isSecureContext', 'navigator'].map(key => [key, Object.getOwnPropertyDescriptor(globalThis, key)]);
  t.after(() => {
    for (const [key, descriptor] of descriptors) {
      if (descriptor) Object.defineProperty(globalThis, key, descriptor);
      else delete globalThis[key];
    }
  });
  const requests = [];
  const stopped = [];
  let state = 'prompt';
  let failure;
  const navigator = {
    mediaDevices: { async getUserMedia(constraints) {
      requests.push(constraints);
      if (failure) throw failure;
      return { getTracks: () => [1, 2].map(track => ({ stop: () => stopped.push(track) })) };
    } },
    permissions: { async query() { return { state }; } }
  };
  Object.defineProperty(globalThis, 'navigator', { configurable: true, value: navigator });
  Object.defineProperty(globalThis, 'isSecureContext', { configurable: true, writable: true, value: false });
  assert.equal(await ui.inspectMedia('camera'), 'insecure');
  assert.equal((await ui.testMedia('camera')).state, 'insecure');
  assert.deepEqual(requests, []);
  globalThis.isSecureContext = true;
  assert.equal(await ui.inspectMedia('microphone'), 'prompt');
  assert.equal((await ui.testMedia('microphone')).state, 'granted');
  assert.equal((await ui.testMedia('camera')).state, 'granted');
  assert.deepEqual(requests, [{ audio: true, video: false }, { audio: false, video: true }]);
  assert.deepEqual(stopped, [1, 2, 1, 2]);
  state = 'denied';
  failure = new DOMException('Denied', 'NotAllowedError');
  const denied = await ui.testMedia('camera');
  assert.equal(denied.state, 'denied');
  assert.match(denied.message, /站点权限/);
  navigator.permissions.query = async () => { throw new TypeError('Not queryable'); };
  assert.equal(await ui.inspectMedia('camera'), 'unqueryable');
  navigator.permissions.query = async () => { throw new Error('Detection failed'); };
  assert.equal(await ui.inspectMedia('camera'), 'failed');
  delete navigator.mediaDevices;
  assert.equal(await ui.inspectMedia('camera'), 'unsupported');
});

test('settings import accepts only validated local preferences, excluding account settings and secrets', () => {
  const local = {
    version: 1,
    general: { defaultHome: '/dashboard', restoreLastPage: true },
    appearance: {
      theme: 'dark', accentColor: '#215d88', fontSize: 16, chatFontSize: 18,
      compactLayout: false, sidebarDefaultExpanded: true, animations: true
    }
  };
  assert.deepEqual(ui.parseDeviceSettings({
    ...local, security: { apiKey: 'not-imported' }, learning: { dailyTargetMinutes: 600 },
    general: { ...local.general, timeZone: 'UTC' }, appearance: { ...local.appearance, unknown: true }
  }), local);
  assert.throws(() => ui.parseDeviceSettings({ ...local, version: 2 }), /设置无效/);
  assert.throws(() => ui.parseDeviceSettings({ ...local, appearance: { ...local.appearance, accentColor: 'invalid' } }), /设置无效/);
});

test('switching trend windows renders the API activity counts including zero days', async t => {
  const trend = count => ({ totalSeconds: 90, days: Array.from({ length: count }, (_, i) => ({
    date: `2026-03-${String(i + 1).padStart(2, '0')}`, studySeconds: i ? 0 : 90, completedTasks: i ? 0 : 1, activities: i ? 0 : 3
  })) });
  let requested;
  t.mock.method(globalThis, 'fetch', async url => { requested = url; return response(trend(30)); });
  mount(t, ui.Trend, { week: trend(7) });
  find('button').click(); await flush();
  assert.equal(requested, '/api/workspace/trends?days=30');
  assert.equal(document.querySelectorAll('circle').length, 30);
  assert.match(find('circle title').textContent, /完成 1 项.*活动 3 次/);
  assert.match(find('circle:last-child title').textContent, /0 秒/);
  find('button').click(); await flush();
  assert.equal(document.querySelectorAll('circle').length, 7);
});

const sessions = '/api/workspace/sessions';
function sessionFixture(t, name = 'notes') {
  const route = ui.testRoute();
  Object.assign(route, { name, fullPath: `/${name}`, meta: { requiresAuth: true } });
  localStorage.setItem('token', 'old-token');
  t.after(() => localStorage.removeItem('token'));
  let now = 0, nextTimer = 0, pointer;
  const timers = new Map();
  let delayedStart;
  const calls = [];
  const heartbeats = [];
  t.mock.getter(document, 'hidden', () => false);
  t.mock.method(document, 'hasFocus', () => true);
  t.mock.method(performance, 'now', () => now);
  t.mock.method(window, 'setTimeout', (fn, ms) => {
    timers.set(++nextTimer, { fn, due: now + ms });
    return nextTimer;
  });
  t.mock.method(window, 'clearTimeout', id => timers.delete(id));
  const listen = window.addEventListener.bind(window);
  t.mock.method(window, 'addEventListener', (name, fn, options) => {
    if (name === 'pointerdown') pointer = fn;
    listen(name, fn, options);
  });
  t.mock.method(globalThis, 'fetch', async (url, options) => {
    const body = options.body && JSON.parse(options.body);
    const sequence = body ? body.sequence : 0;
    if (url.endsWith('/heartbeat')) heartbeats.push(body);
    calls.push([url, sequence, options.headers.Authorization]);
    if (url === sessions && delayedStart) return delayedStart;
    return response({ id: 'session', sequence, endedAt: null });
  });
  return {
    route, calls, heartbeats,
    click: (selector, isTrusted = true) => pointer({ isTrusted, target: find(selector) }),
    delayStart() {
      let resolve;
      delayedStart = new Promise(done => { resolve = done; });
      return () => {
        resolve(response({ id: 'session', sequence: 0, endedAt: null }));
        delayedStart = undefined;
      };
    },
    tick(ms = 15_000) {
      now += ms;
      for (const [id, { fn, due }] of timers) {
        if (due <= now) { timers.delete(id); fn(); }
      }
    }
  };
}

test('session ignores sidebar and synthetic input and does not send a queued heartbeat after blur', async t => {
  const { calls, click, tick } = sessionFixture(t);
  mount(t, { setup() { ui.useLearningSession(); return () => ui.h('div'); } });
  click('aside');
  click('main', false);
  await ui.pendingSessionEnd();
  assert.deepEqual(calls, []);
  click('main div');
  await ui.pendingSessionEnd();
  tick();
  await ui.pendingSessionEnd();
  tick();
  window.dispatchEvent(new window.Event('blur'));
  await ui.pendingSessionEnd();
  assert.deepEqual(calls, [
    [sessions, 0, 'Bearer old-token'],
    [`${sessions}/session/heartbeat`, 1, 'Bearer old-token'],
    [`${sessions}/session/finish`, 0, 'Bearer old-token']
  ]);
});

test('navigation closes a late start with its original token, not the incoming account', async t => {
  const { calls, click, route, delayStart } = sessionFixture(t, 'note-detail');
  const resolveStart = delayStart();
  mount(t, { setup() { ui.useLearningSession(); return () => ui.h('div'); } });
  click('main div');
  await flush();
  assert.equal(calls.length, 1);
  localStorage.setItem('token', 'new-token');
  route.fullPath = '/notes/another-note';
  click('main div');
  resolveStart();
  await ui.pendingSessionEnd();
  assert.deepEqual(calls, [
    [sessions, 0, 'Bearer old-token'],
    [`${sessions}/session/finish`, 0, 'Bearer old-token'],
    [sessions, 0, 'Bearer new-token']
  ]);
});

test('same-name route changes stop the interval even with the same token', async t => {
  const { calls, click, route, tick } = sessionFixture(t, 'note-detail');
  mount(t, { setup() { ui.useLearningSession(); return () => ui.h('div'); } });
  click('main div');
  await ui.pendingSessionEnd();
  tick();
  route.fullPath = '/notes/new-document';
  await ui.pendingSessionEnd();
  assert.deepEqual(calls.map(([url]) => url), [sessions, `${sessions}/session/finish`]);
});

test('task timer survives navigation and stays attached while reading and recording', async t => {
  const { calls, route, tick, click, heartbeats, delayStart } = sessionFixture(t, 'learning');
  const recording = ui.reactive({ status: 'idle', activeRecordId: null });
  let task, reader;
  const Page = { setup() {
    task = ui.useTaskTimer();
    reader = ui.useReadingTimer();
    return () => ui.h('div');
  } };
  mount(t, { setup() {
    ui.useLearningSession(recording);
    return () => ui.h(Page, { key: route.fullPath });
  } });
  const resolveStart = delayStart();
  task.start('task-1');
  await flush();
  Object.assign(route, { name: 'knowledge', fullPath: '/knowledge' });
  resolveStart();
  await ui.pendingSessionEnd();
  for (const [name, fullPath] of [['knowledge-detail', '/knowledge/a'], ['note-detail', '/notes/b'],
    ['recording', '/recording'], ['dashboard', '/dashboard'], ['learning', '/learning?status=all']]) {
    Object.assign(route, { name, fullPath });
    await ui.nextTick();
    click('main div');
    if (name === 'knowledge-detail') {
      reader.start(() => true);
      assert.equal(reader.active(), false);
      reader.stop();
    }
    if (name === 'recording') {
      recording.status = 'requesting';
      recording.activeRecordId = 'audio';
      recording.status = 'recording';
    }
    tick();
    await ui.pendingSessionEnd();
    assert.equal(task.activeId(), 'task-1');
  }
  assert.deepEqual(heartbeats, [1, 2, 3, 4, 5].map(sequence => ({ sequence, active: true, taskId: 'task-1' })));
  task.stop('another-task');
  assert.equal(task.activeId(), 'task-1');
  task.stop('task-1');
  tick();
  await ui.pendingSessionEnd();
  assert.equal(task.activeId(), undefined);
  assert.deepEqual(calls.map(([url]) => url), [sessions, ...Array(5).fill(`${sessions}/session/heartbeat`), `${sessions}/session/finish`]);
});

test('task timer stops on blur, account change and exit from authenticated routes', async t => {
  const { calls, route, tick, heartbeats } = sessionFixture(t, 'learning');
  let task;
  const Page = { setup() { task = ui.useTaskTimer(); return () => ui.h('div'); } };
  mount(t, { setup() { ui.useLearningSession(); return () => ui.h(Page); } });
  for (const end of [
    () => window.dispatchEvent(new window.Event('blur')),
    () => { localStorage.setItem('token', 'other-token'); route.fullPath = '/learning?status=all'; },
    () => Object.assign(route, { meta: {}, name: 'login', fullPath: '/login' })
  ]) {
    task.start('task-1');
    await ui.pendingSessionEnd();
    tick();
    end();
    await ui.pendingSessionEnd();
    assert.equal(task.activeId(), undefined);
  }
  assert.deepEqual(heartbeats, []);
  assert.deepEqual(calls.filter(([url]) => url.endsWith('/finish')).map(([, , token]) => token),
    ['Bearer old-token', 'Bearer old-token', 'Bearer other-token']);
});

test('explicit reading does not require input but stops at the fifteen minute deadline', async t => {
  const { calls, tick } = sessionFixture(t, 'knowledge-detail');
  let reading;
  const Reader = { setup() { reading = ui.useReadingTimer(); return () => ui.h('div'); } };
  mount(t, { setup() { ui.useLearningSession(); return () => ui.h(Reader); } });
  reading.start(() => true);
  await ui.pendingSessionEnd();
  assert.equal(reading.active(), true);
  for (let n = 1; n <= 60; n++) {
    tick();
    await ui.pendingSessionEnd();
  }
  // The deadline check queues the finish after the last heartbeat check.
  await ui.pendingSessionEnd();
  assert.equal(reading.active(), false);
  assert.deepEqual(calls.slice(1, -1).map(([, sequence]) => sequence), Array.from({ length: 59 }, (_, n) => n + 1));
  assert.equal(calls.at(-1)[0], `${sessions}/session/finish`);
});

test('recording counts without input only while actively recording on its page', async t => {
  const { calls, tick } = sessionFixture(t, 'recording');
  const recording = ui.reactive({ status: 'idle', activeRecordId: null });
  mount(t, { setup() { ui.useLearningSession(recording); return () => ui.h('div'); } });
  recording.status = 'requesting';
  recording.activeRecordId = 'audio';
  assert.deepEqual(calls, []);
  recording.status = 'recording';
  await ui.pendingSessionEnd();
  for (let n = 0; n < 3; n++) { tick(); await ui.pendingSessionEnd(); }
  recording.status = 'paused';
  await ui.pendingSessionEnd();
  tick(60_000);
  await ui.pendingSessionEnd();
  assert.equal(calls.length, 5);
  assert.deepEqual(calls.slice(1, -1).map(([, sequence]) => sequence), [1, 2, 3]);
  assert.equal(calls.at(-1)[0], `${sessions}/session/finish`);
  recording.status = 'recording';
  await ui.pendingSessionEnd();
  assert.equal(calls.at(-1)[0], sessions);
});
