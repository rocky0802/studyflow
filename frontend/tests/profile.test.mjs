import assert from 'node:assert/strict';
import { test } from 'node:test';
import { readFile } from 'node:fs/promises';
import { build } from 'esbuild';
import { parse, compileScript } from '@vue/compiler-sfc';
import { JSDOM } from 'jsdom';

const dom = new JSDOM('<!doctype html><html><body></body></html>', { url: 'http://localhost' });
for (const name of ['window', 'document', 'Document', 'HTMLElement', 'Element', 'SVGElement', 'Node', 'localStorage', 'sessionStorage', 'history']) globalThis[name] = dom.window[name];
globalThis.requestAnimationFrame = callback => setTimeout(() => callback(Date.now()), 0);
globalThis.cancelAnimationFrame = clearTimeout;
globalThis.getComputedStyle = dom.window.getComputedStyle.bind(dom.window);
Error.prepareStackTrace = (error, frames) => `${error.name}: ${error.message}\n${frames.map(frame => `    at ${frame.getFunctionName() || '<anonymous>'} (${frame.getFileName()?.startsWith('data:') ? 'compiled-profile' : frame.getFileName()}:${frame.getLineNumber()})`).join('\n')}`;
globalThis.location = dom.window.location;
dom.window.matchMedia = media => ({ media, matches: false, addEventListener() {}, removeEventListener() {} });
dom.window.HTMLDialogElement.prototype.showModal = function () { this.setAttribute('open', ''); };
dom.window.HTMLDialogElement.prototype.close = function () { this.removeAttribute('open'); };

async function compile(mode) {
  const result = await build({
    stdin: { contents: `export { default as ProfileView } from './src/modules/profile/views/ProfileView.vue';
      export { default as LoginForm } from './src/modules/auth/components/LoginForm.vue';
      export { default as WelcomeGreeting } from './src/modules/chat/components/WelcomeGreeting.vue';
      export { useUserStore } from './src/modules/auth/stores/user.store.ts';
      export { useRecordingStore } from './src/modules/recording/stores/recording.store.ts';
      export { useLearningProfileStore } from './src/modules/profile/composables/useLearningProfile.ts';
      export { profileApi, requireProfileBackend } from './src/modules/profile/api/profile.api.ts';
      export { ApiError } from './src/shared/api/client.ts';
      export { createApp, h, nextTick } from 'vue';
      export { createPinia, setActivePinia } from 'pinia';
      export { createRouter, createMemoryHistory, RouterView } from 'vue-router';`, resolveDir: process.cwd() },
    bundle: true, write: false, platform: 'node', format: 'esm', mainFields: ['module', 'main'],
    alias: { '@': `${process.cwd()}/src`, 'vue': `${process.cwd()}/node_modules/vue/dist/vue.runtime.esm-bundler.js` },
    define: { 'import.meta.env': JSON.stringify({ VITE_PROFILE_MODE: mode, VITE_API_BASE_URL: '/api' }), __VUE_OPTIONS_API__: 'true', __VUE_PROD_DEVTOOLS__: 'false', __VUE_PROD_HYDRATION_MISMATCH_DETAILS__: 'false' },
    plugins: [{ name: 'vue-test', setup(builder) {
      builder.onLoad({ filter: /\.vue$/ }, async args => {
        const source = await readFile(args.path, 'utf8'); const { descriptor } = parse(source, { filename: args.path });
        return { contents: compileScript(descriptor, { id: args.path, inlineTemplate: true }).content, loader: 'ts' };
      });
      builder.onLoad({ filter: /\.css$/ }, () => ({ contents: '', loader: 'js' }));
    } }]
  });
  return import(`data:text/javascript;base64,${Buffer.from(result.outputFiles[0].text).toString('base64')}`);
}
const demo = await compile('demo'); const real = await compile('api');
const flush = async api => { for (let i = 0; i < 5; i++) { await Promise.resolve(); await api.nextTick(); } };
function setupIdentity() { localStorage.clear(); sessionStorage.clear(); localStorage.setItem('token', 'test-only-session'); sessionStorage.setItem('studyflow.user.display-name', '小流同学'); sessionStorage.setItem('studyflow.user.email', 'learner@example.test'); sessionStorage.setItem('studyflow.user.id', '42'); }
async function mount(api) {
  setupIdentity(); const pinia = api.createPinia(); api.setActivePinia(pinia);
  const router = api.createRouter({ history: api.createMemoryHistory(), routes: [{ path: '/profile', component: api.ProfileView }, ...['bot', 'dashboard', 'login', 'recording', 'knowledge', 'notes'].map(page => ({ path: `/${page}`, component: { render: () => api.h('div', page) } }))] });
  await router.push('/profile'); const host = document.createElement('div'); document.body.append(host);
  const errors = [];
  const app = api.createApp({ render: () => api.h('div', [api.h(api.RouterView), api.h(api.WelcomeGreeting)]) }); app.config.errorHandler = error => { errors.push(error.message); }; app.use(pinia); app.use(router); app.mount(host); await flush(api);
  return { host, router, user: api.useUserStore(pinia), learning: api.useLearningProfileStore(pinia), close() { app.unmount(); host.remove(); assert.deepEqual(errors, [], 'No component runtime errors'); } };
}
const button = (label, root = document) => [...root.querySelectorAll('button')].find(v => v.textContent.trim() === label);
async function click(api, label, root = document) { const target = button(label, root); assert.ok(target, `Button ${label}`); assert.equal(target.disabled, false, label); target.click(); await flush(api); }
async function fill(api, selector, value) { const input = document.querySelector(selector); assert.ok(input, selector); input.value = value; input.dispatchEvent(new dom.window.Event('input', { bubbles: true })); await flush(api); }
async function submit(api, selector) { document.querySelector(selector).dispatchEvent(new dom.window.Event('submit', { bubbles: true, cancelable: true })); await flush(api); }

async function mountAccount() {
  const writes = [];
  globalThis.fetch = async (url, options) => {
    const path = url.split('?')[0].replace('/api/users/me', '');
    if (options.method === 'POST') writes.push([path, options.body && JSON.parse(options.body)]);
    const profile = { id: sessionStorage.getItem('studyflow.user.id'), username: '用户', email: 'learner@example.test', emailVerified: false };
    const values = {
      '': profile, '/statistics': {}, '/sessions': [], '/login-history': { items: [], total: 0 },
      '/data/statistics': { ocr: 7, tasks: 2 }, '/email/verify': { ...profile, emailVerified: true },
      '/data/export': { id: 'export-1', status: 'completed', message: '导出完成' },
      '/data/delete': { deleted: 4, skippedActive: 1, failed: 0, remaining: 1 },
      '/email/change/confirm': { ...profile, email: 'new@example.test', emailVerified: true },
      '/email/verification-code': { requestId: 'verify' }, '/email/change/request': { requestId: 'change' },
      '/deletion/request': { requestId: 'delete' }, '/password/change': null, '/deletion/confirm': null
    };
    assert.ok(Object.hasOwn(values, path), path);
    return { ok: true, status: values[path] === null ? 204 : 200, json: async () => ({ success: true, data: values[path] }) };
  };
  return { ...await mount(real), writes };
}

async function assertSignedOut(ctx, change) {
  await new Promise(resolve => setImmediate(resolve));
  assert.equal(localStorage.getItem('token'), null, document.querySelector('.pf-field-error')?.textContent);
  assert.equal(sessionStorage.getItem('studyflow.user.id'), null);
  assert.equal(ctx.user.profile.id, '');
  assert.equal(ctx.router.currentRoute.value.path, '/login');
  assert.equal(ctx.router.currentRoute.value.query.change, change);
}

test('password recovery requests only the email, supports retry and returns to a blank password', async t => {
  localStorage.clear(); sessionStorage.clear();
  const calls = [];
  t.mock.method(globalThis, 'fetch', async (url, init) => {
    calls.push([url, init.method, JSON.parse(init.body)]);
    return { status: [202, 400, 204][calls.length - 1], json: async () => ({ message: '验证码无效' }) };
  });
  const router = real.createRouter({ history: real.createMemoryHistory(), routes: [{ path: '/login', component: real.LoginForm }] });
  await router.push('/login');
  const host = document.createElement('div'); document.body.append(host);
  const app = real.createApp(real.LoginForm).use(real.createPinia()).use(router);
  app.mount(host);
  t.after(() => { app.unmount(); host.remove(); });
  const email = 'learner@example.test';
  await fill(real, '#user-email', email); await fill(real, '#password', 'old-password');
  await click(real, '忘记密码?'); await submit(real, '.login-form');
  assert.deepEqual(calls[0], ['/api/auth/password-reset/request', 'POST', { email }]);
  assert.equal(host.querySelector('#password').value, '');
  assert.equal(host.querySelector('#user-email').readOnly, true);
  await fill(real, '#reset-code', '012345'); await fill(real, '#password', 'short');
  await submit(real, '.login-form'); assert.equal(calls.length, 1);
  await fill(real, '#password', 'new-password'); await submit(real, '.login-form');
  assert.match(host.querySelector('[role=alert]').textContent, /验证码无效/);
  await fill(real, '#reset-code', '123456'); await submit(real, '.login-form');
  assert.deepEqual(calls[2], ['/api/auth/password-reset/confirm', 'POST', { email, code: '123456', newPassword: 'new-password' }]);
  assert.match(host.querySelector('[role=status]').textContent, /密码已重置/);
  assert.equal(host.querySelector('#password').value, '');
  assert.ok(button('登录')); assert.equal(localStorage.getItem('token'), null);
});

test('data shortcuts preselect only allowed exports or focus cleanup without writing', async () => {
  const ctx = await mountAccount();
  try {
    for (const kind of ['notes', 'conversations']) {
      await ctx.router.push(`/profile?tab=data&export=${kind}`); await flush(real);
      assert.ok(document.querySelector('dialog[open] #pf-export-form'));
      assert.deepEqual([...document.querySelectorAll('.pf-export-options input:checked')].map(input => input.value), [kind]);
      await click(real, '取消');
    }
    await ctx.router.push('/profile?tab=data&export=all'); await flush(real);
    assert.equal(document.querySelector('dialog[open]'), null);
    await ctx.router.push('/profile?tab=data&action=cleanup'); await flush(real);
    assert.equal(document.activeElement.getAttribute('aria-label'), '历史数据清理');
    assert.deepEqual(ctx.writes, []);
  } finally { ctx.close(); }
});

test('verify current email without logout, reject invalid codes and reauthenticate after changing email', async () => {
  const ctx = await mountAccount();
  try {
    await click(real, '账号安全'); await click(real, '验证邮箱'); await submit(real, '#pf-email-change');
    await fill(real, '#pf-email-code', '123'); await submit(real, '#pf-email-change');
    assert.match(document.querySelector('#pf-email-change .pf-field-error').textContent, /6 位/);
    assert.equal(ctx.writes.length, 1);
    await fill(real, '#pf-email-code', '012345'); await submit(real, '#pf-email-change');
    assert.equal(ctx.user.profile.emailVerified, true);
    assert.equal(button('验证邮箱'), undefined);
    assert.equal(localStorage.getItem('token'), 'test-only-session');
    assert.deepEqual(ctx.writes.at(-1), ['/email/verify', { requestId: 'verify', code: '012345' }]);
    await click(real, '更换邮箱'); await fill(real, '#pf-verify-password', 'old-password');
    await fill(real, '#pf-new-email', 'new@example.test'); await submit(real, '#pf-email-change');
    assert.deepEqual(ctx.writes.at(-1), ['/email/change/request', { currentPassword: 'old-password', newEmail: 'new@example.test' }]);
    await fill(real, '#pf-email-code', '123456'); await submit(real, '#pf-email-change');
    assert.deepEqual(ctx.writes.at(-1), ['/email/change/confirm', { requestId: 'change', code: '123456' }]);
    await assertSignedOut(ctx, 'email');
  } finally { ctx.close(); }
});

test('password change waits for recording save and clears the session after success', async () => {
  const ctx = await mountAccount();
  try {
    await click(real, '账号安全'); await click(real, '修改密码');
    await fill(real, '#pf-currentPassword', 'old-password'); await fill(real, '#pf-newPassword', 'new-password');
    await fill(real, '#pf-confirmPassword', 'new-password');
    const store = real.useRecordingStore(); store.status = 'saving';
    await submit(real, '#pf-password-form');
    assert.match(document.querySelector('#pf-password-form .pf-field-error').textContent, /录音/);
    assert.equal(ctx.writes.length, 0);
    store.status = 'idle'; await submit(real, '#pf-password-form');
    assert.deepEqual(ctx.writes, [['/password/change', { currentPassword: 'old-password', newPassword: 'new-password' }]]);
    await assertSignedOut(ctx, 'password');
  } finally { ctx.close(); }
});

test('data management shows imported OCR counts and requires explicit confirmation before deactivation', async () => {
  const ctx = await mountAccount();
  try {
    await click(real, '数据管理');
    assert.match(document.querySelector('.pf-data-grid').textContent, /7知识库 OCR 文档/);
    await click(real, '申请注销账号'); await fill(real, '#pf-delete-password', 'old-password'); await submit(real, '#pf-delete-account');
    await fill(real, '#pf-delete-confirm', '注销'); await submit(real, '#pf-delete-account');
    assert.deepEqual(ctx.writes, [['/deletion/request', { currentPassword: 'old-password' }]]);
    assert.equal(localStorage.getItem('token'), 'test-only-session');
    await fill(real, '#pf-delete-confirm', '注销账号'); await submit(real, '#pf-delete-account');
    assert.deepEqual(ctx.writes.at(-1), ['/deletion/confirm', { requestId: 'delete', confirmation: '注销账号' }]);
    await assertSignedOut(ctx, 'deletion');
  } finally { ctx.close(); }
});

test('data management exports selected types and confirms conversation deletion twice', async () => {
  const ctx = await mountAccount();
  try {
    await click(real, '数据管理'); await click(real, '创建导出');
    document.querySelector('.pf-export-options input[value="notes"]').click();
    await flush(real); await submit(real, '#pf-export-form');
    assert.deepEqual(ctx.writes, [['/data/export', { types: ['notes'], format: 'json' }]]);
    assert.ok(button('下载 JSON'));
    await click(real, '清理记录'); await click(real, '继续');
    assert.equal(ctx.writes.length, 1);
    await click(real, '永久清理'); await flush(real);
    assert.deepEqual(ctx.writes.at(-1), ['/data/delete', { type: 'conversations', scope: 'all', confirmation: 'DELETE_CONVERSATIONS' }]);
    assert.match(ctx.host.textContent, /已删除 4 条，跳过生成中 1 条，失败 0 条，剩余 1 条/);
  } finally { ctx.close(); }
});

test('failed local audio writes do not create phantom recording entries', async () => {
  const ctx = await mountAccount();
  try {
    const store = real.useRecordingStore();
    await assert.rejects(store.importRecord(new File(['audio'], 'test.mp3')), /不支持本地音频存储/);
    assert.equal(store.records.length, 0);
    assert.equal(localStorage.getItem('studyflow.recordings.v1:42'), null);
  } finally { ctx.close(); }
});

test('recording cleanup deletes only confirmed saved audio and reloads the index on account changes', async t => {
  const audio = new Set(['saved', 'other']); const chunks = [];
  const db = { close() {}, transaction() {
    const tx = { objectStore(name) { return {
      count(id) {
        const request = { result: Number(audio.has(id)) };
        queueMicrotask(() => request.onsuccess());
        return request;
      },
      delete(key) { if (name === 'audio') audio.delete(key); else chunks.push(key); }
    }; } };
    queueMicrotask(() => queueMicrotask(() => tx.oncomplete()));
    return tx;
  } };
  window.indexedDB = globalThis.indexedDB = { open() {
    const request = { result: db }; queueMicrotask(() => request.onsuccess()); return request;
  } };
  globalThis.IDBKeyRange = { bound: (low, high) => [low, high] };
  t.after(() => { delete window.indexedDB; delete globalThis.indexedDB; delete globalThis.IDBKeyRange; });
  const ctx = await mountAccount();
  try {
    const key = 'studyflow.recordings.v1:42'; const other = 'studyflow.recordings.v1:43';
    const rows = [{ id: 'saved' }, { id: 'unfinished' }];
    localStorage.setItem(key, JSON.stringify(rows)); localStorage.setItem(other, JSON.stringify([{ id: 'other' }]));
    await click(real, '数据管理'); await flush(real);
    assert.match(document.querySelector('.pf-data-grid').textContent, /云端录音本机：1 个录音文件/);
    await click(real, '清理录音'); await click(real, '继续');
    assert.equal(audio.has('saved'), true);
    audio.add('new'); localStorage.setItem(key, JSON.stringify([...rows, { id: 'new' }]));
    await click(real, '永久删除录音'); await flush(real);
    assert.deepEqual([...audio], ['other', 'new']);
    assert.deepEqual(chunks, [['saved:', 'saved:\uffff']]);
    assert.deepEqual(JSON.parse(localStorage.getItem(key)), [{ id: 'unfinished' }, { id: 'new' }]);
    const store = real.useRecordingStore();
    await flush(real);
    assert.deepEqual(store.records.map(row => row.id), ['new']);
    ctx.user.updateProfile({ ...ctx.user.profile, id: '43' });
    await flush(real);
    assert.deepEqual(store.records.map(row => row.id), ['other']);
    assert.deepEqual(JSON.parse(localStorage.getItem(other)), [{ id: 'other' }]);
    await assert.rejects(store.clearSaved('42', new Set(['new'])), /账号已变更/);
    assert.equal(audio.has('new'), true);
  } finally { ctx.close(); }
});

test('profile renders five tabs, never invents statistics, validates and synchronizes identity', async () => {
  let fetches = 0; globalThis.fetch = async () => { fetches++; throw new Error('Preview must not call backend'); };
  const ctx = await mount(demo);
  try {
    assert.equal(document.querySelectorAll('[role=tab]').length, 5);
    assert.deepEqual([...document.querySelectorAll('.pf-stat-label')].map(v => v.textContent.trim()),
      ['累计学习时长', '今日学习时长', 'AI 对话次数', '学习笔记', '已完成学习任务', 'OCR 识别记录']);
    assert.deepEqual([...document.querySelectorAll('.pf-stat-value strong')].map(v => v.textContent.trim()), Array(6).fill('—'));
    assert.equal(button('编辑资料'), undefined);
    assert.ok(ctx.host.querySelector('#pf-tab-panel .pf-form-card #pf-username'));
    assert.equal(button('保存修改').disabled, true);
    await fill(demo, '#pf-username', ' '); await submit(demo, '.pf-form-card form');
    assert.match(document.querySelector('.pf-form-error').textContent, /2～20/);
    assert.equal(ctx.user.displayName, '小流同学');
    await fill(demo, '#pf-username', '  新的学习者  '); await submit(demo, '.pf-form-card form');
    assert.equal(ctx.user.displayName, '新的学习者');
    assert.match(document.querySelector('.pf-name-row').textContent, /新的学习者/);
    assert.match(document.querySelector('.welcome-greeting').textContent, /新的学习者/);
    assert.equal(sessionStorage.getItem('studyflow.user.display-name'), '小流同学', 'Preview must not persist a real identity update');
    assert.match(document.querySelector('.pf-toast-message').textContent, /尚未同步至服务器/);
    assert.equal(button('保存修改').disabled, true);
    assert.equal(fetches, 0);
  } finally { ctx.close(); }
});

test('dirty tab changes and router navigation require an explicit discard', async () => {
  const ctx = await mount(demo);
  try {
    await fill(demo, '#pf-bio', '未保存的学习目标');
    await click(demo, '账号安全');
    assert.ok(document.querySelector('dialog[open]'));
    assert.equal(document.querySelector('[aria-selected=true]').textContent.trim(), '个人资料');
    await click(demo, '继续编辑 / 取消');
    assert.equal(document.querySelector('#pf-bio').value, '未保存的学习目标');
    const navigation = ctx.router.push('/dashboard'); await flush(demo);
    assert.ok(document.querySelector('dialog[open]'));
    await click(demo, '继续编辑 / 取消'); await navigation;
    assert.equal(ctx.router.currentRoute.value.path, '/profile');
    await click(demo, '账号安全'); await click(demo, '放弃并离开');
    assert.equal(document.querySelectorAll('#pf-bio').length, 0);
    assert.equal(document.querySelector('[aria-selected=true]').textContent.trim(), '账号安全');
  } finally { ctx.close(); }
});

test('security, binding and export previews reject server-only actions without fake success', async () => {
  const ctx = await mount(demo);
  try {
    await click(demo, '账号安全'); await click(demo, '修改密码');
    await fill(demo, '#pf-currentPassword', 'test-current'); await fill(demo, '#pf-newPassword', 'test-new-password'); await fill(demo, '#pf-confirmPassword', 'different');
    await submit(demo, '#pf-password-form'); assert.match(document.querySelector('.pf-field-error').textContent, /不一致/);
    await fill(demo, '#pf-confirmPassword', 'test-new-password'); await submit(demo, '#pf-password-form');
    assert.match(document.querySelector('.pf-field-error').textContent, /需要账户管理后端/);
    assert.equal(localStorage.length, 1); assert.equal([...Array(sessionStorage.length)].map((_, i) => sessionStorage.getItem(sessionStorage.key(i))).some(v => v.includes('test-new-password')), false);
    await click(demo, '取消', document.querySelector('dialog[open]'));
    await click(demo, '第三方绑定'); await click(demo, '绑定 QQ');
    assert.equal(button('申请绑定码').disabled, true);
    assert.match(document.querySelector('dialog .pf-field-error').textContent, /需要账户管理后端/);
    assert.equal(document.querySelector('.pf-code-panel code'), null);
    document.querySelector('dialog[open]').dispatchEvent(new dom.window.Event('cancel', { cancelable: true })); await flush(demo);
    await click(demo, '数据管理'); await click(demo, '创建导出');
    assert.equal(button('创建 JSON 导出').disabled, true);
    await submit(demo, '#pf-export-form');
    assert.equal(document.querySelector('dialog .pf-field-error'), null);
    const option = document.querySelector('.pf-export-options input'); option.click(); await flush(demo);
    assert.equal(button('创建 JSON 导出').disabled, false);
    await submit(demo, '#pf-export-form');
    assert.match(document.querySelector('dialog .pf-field-error').textContent, /需要账户管理后端/);
  } finally { ctx.close(); }
});

test('QQ binding refreshes availability, auto-selects only a sole eligible bot and sends the chosen id', async () => {
  const bots = [{ botId: 'a', botName: '助手 A', available: false, reason: '网关未连接' }];
  const issued = [];
  let bound = false;
  globalThis.fetch = async (url, options) => {
    const binding = { platform: 'qq', status: bound ? 'bound' : 'unbound' };
    let data = { id: '42', username: '测试用户', email: 'test@example.test' };
    if (url.endsWith('/bindings')) data = [binding];
    if (url.endsWith('/bindings/qq/status')) data = binding;
    if (url.endsWith('/bindings/qq/bots')) data = structuredClone(bots);
    if (url.includes('/bindings/qq/code?')) {
      const botId = new URL(url, location.href).searchParams.get('botId');
      issued.push([options.method, botId]);
      data = { ...bots.find(b => b.botId === botId), code: 'test', command: '绑定StudyFlow test', serverNow: '2026-01-01T16:00:00Z', expiresAt: '2026-01-01T16:05:00Z' };
    }
    return { ok: true, status: 200, json: async () => ({ success: true, data }) };
  };
  const ctx = await mount(real);
  try {
    await click(real, '第三方绑定'); await click(real, '绑定 QQ');
    assert.match(document.querySelector('dialog[open]').textContent, /网关未连接/);
    assert.equal(button('申请绑定码').disabled, true);
    bots.push({ botId: 'b', botName: '助手 B', available: true });
    await click(real, '刷新机器人状态'); await flush(real);
    assert.deepEqual(issued, [['POST', 'b']]);
    assert.match(document.querySelector('.pf-code-panel').textContent, /助手 B.*绑定StudyFlow test.*北京时间.*00:05/);
    document.querySelector('dialog[open]').dispatchEvent(new dom.window.Event('cancel', { cancelable: true })); await flush(real);
    bots[0].available = true;
    await click(real, '绑定 QQ');
    assert.equal(issued.length, 1);
    const select = document.querySelector('[aria-label="绑定机器人"]');
    select.value = 'a'; select.dispatchEvent(new dom.window.Event('change', { bubbles: true })); await flush(real);
    assert.deepEqual(issued, [['POST', 'b'], ['POST', 'a']]);
    bound = true;
    await click(real, '刷新绑定状态'); await flush(real);
    assert.equal(document.querySelector('dialog[open]'), null);
    assert.ok(button('解除绑定'));
  } finally { ctx.close(); }
});

test('learning profile starts empty, saves only explicit selections and keeps preview context off', async () => {
  const ctx = await mount(demo);
  try {
    await click(demo, '学习档案');
    assert.equal(document.querySelectorAll('.pf-tag.selected').length, 0);
    assert.equal(ctx.learning.profile.personalizationEnabled, false);
    await click(demo, 'Python');
    await fill(demo, '#pf-school', '测试学校');
    document.querySelector('.pf-consent-row input').click(); await flush(demo);
    await submit(demo, '.pf-learning-form');
    assert.deepEqual([...ctx.learning.profile.learningDirections], ['Python']);
    assert.equal(ctx.learning.profile.school, '测试学校');
    assert.equal('tutoringContext' in ctx.learning, false, 'The frontend does not assemble model context');
    assert.equal(button('保存学习档案').disabled, true);
    await click(demo, '个人资料'); await click(demo, '学习档案');
    assert.equal(document.querySelector('#pf-school').value, '测试学校');
    assert.deepEqual([...ctx.learning.profile.learningGoals], []);
  } finally { ctx.close(); }
});

test('API adapter uses the existing /api prefix and real HTTP authorization states', async () => {
  setupIdentity(); let request;
  globalThis.fetch = async (url, options) => { request = { url, options }; return { ok: true, status: 200, json: async () => ({ success: true, data: { id: '42', username: '服务器用户名', email: 'learner@example.test' } }) }; };
  await real.profileApi.update({ username: '服务器用户名', bio: '简介' });
  assert.equal(request.url, '/api/users/me'); assert.equal(request.options.method, 'PATCH'); assert.equal(request.options.headers.Authorization, 'Bearer test-only-session');
  for (const [status, message] of [[401, '登录已过期'], [403, '没有执行此操作的权限']]) {
    globalThis.fetch = async () => ({ ok: false, status, json: async () => ({}) });
    await assert.rejects(real.profileApi.me(), error => error instanceof real.ApiError && error.status === status && error.message.includes(message));
  }
  globalThis.fetch = async () => ({ ok: false, status: 403, json: async () => ({ success: false, code: 'REQUEST_REJECTED', message: '测试用的后端错误详情。' }) });
  await assert.rejects(real.profileApi.me(), error => error instanceof real.ApiError && error.code === 'REQUEST_REJECTED' && error.message.includes('测试用的后端错误详情'));
});

test('avatar upload sends an authenticated multipart request and reports progress, rejection and abort', async t => {
  setupIdentity();
  let request;
  class Xhr {
    upload = {};
    headers = {};
    constructor() { request = this; }
    open(method, url) { Object.assign(this, { method, url }); }
    setRequestHeader(name, value) { this.headers[name] = value; }
    send(body) { this.body = body; }
    respond(status, response) {
      Object.assign(this, { status, response });
      this.onload();
      this.onloadend();
    }
    abort() { this.onabort(); this.onloadend(); }
  }
  const original = Object.getOwnPropertyDescriptor(globalThis, 'XMLHttpRequest');
  Object.defineProperty(globalThis, 'XMLHttpRequest', { configurable: true, writable: true, value: Xhr });
  t.after(() => {
    if (original) Object.defineProperty(globalThis, 'XMLHttpRequest', original);
    else delete globalThis.XMLHttpRequest;
  });
  const file = new File(['image'], 'avatar.png', { type: 'image/png' });
  const controller = new AbortController();
  const progress = [];
  const upload = real.profileApi.uploadAvatar(file, value => progress.push(value), controller.signal);
  assert.equal(request.url, '/api/users/me/avatar');
  assert.equal(request.method, 'POST');
  assert.equal(request.headers.Authorization, 'Bearer test-only-session');
  assert.equal(request.headers['Content-Type'], undefined);
  assert.ok(request.body instanceof FormData);
  assert.equal(request.body.get('file').name, file.name);
  request.upload.onprogress({ lengthComputable: false, loaded: 1, total: 0 });
  request.upload.onprogress({ lengthComputable: true, loaded: 1, total: 4 });
  assert.deepEqual(progress, [25]);
  const profile = { id: '42', avatarUrl: '/api/avatars/42.png' };
  request.respond(200, { success: true, data: profile });
  assert.deepEqual(await upload, profile);

  const rejected = real.profileApi.uploadAvatar(file, () => {}, controller.signal);
  request.respond(400, { success: false, code: 'INVALID_REQUEST', message: 'Invalid image' });
  await assert.rejects(rejected, error => error instanceof real.ApiError && error.status === 400 && error.message === 'Invalid image');
  const cancelled = real.profileApi.uploadAvatar(file, () => {}, controller.signal);
  controller.abort();
  await assert.rejects(cancelled, /上传已取消/);
});

test('real profile failures retain drafts and learning load failure prevents destructive overwrite', async () => {
  globalThis.fetch = async url => ({ ok: true, status: 200, json: async () => ({ success: true, data: url.endsWith('/statistics') ? { totalStudyMinutes: 90, totalConversations: 2, totalNotes: 1, completedTasks: 0 } : { id: '42', username: '真实用户名', email: 'learner@example.test', emailVerified: true } }) });
  const ctx = await mount(real);
  try {
    assert.equal(ctx.user.displayName, '真实用户名');
    globalThis.fetch = async () => { throw new Error('offline'); };
    await fill(real, '#pf-username', '保留的草稿'); await submit(real, '.pf-form-card form');
    assert.match(document.querySelector('.pf-form-error').textContent, /无法连接后端/);
    assert.equal(document.querySelector('#pf-username').value, '保留的草稿');
    assert.equal(ctx.user.displayName, '真实用户名');
    await click(real, '学习档案'); await click(real, '放弃并离开');
    assert.match(document.querySelector('.pf-notice.pf-error').textContent, /无法连接后端/);
    assert.equal(document.querySelector('.pf-learning-form fieldset').disabled, true);
    assert.equal(button('保存学习档案').disabled, true);
    assert.equal(ctx.learning.loaded, false);
  } finally { ctx.close(); }
});

test('learning form sends consent only on save and reloads server state on reentry', async () => {
  let profile = { personalizationEnabled: false }, reads = 0;
  const writes = [];
  globalThis.fetch = async (url, options) => {
    let data = { id: '42', username: '用户', email: 'learner@example.test' };
    if (url === '/api/users/me/learning-profile') {
      assert.equal(options.headers.Authorization, 'Bearer test-only-session');
      if (options.method === 'PUT') {
        profile = JSON.parse(options.body); writes.push(profile);
      } else reads++;
      data = profile;
    }
    return { ok: true, status: 200, json: async () => ({ success: true, data }) };
  };
  const ctx = await mount(real);
  try {
    await click(real, '学习档案');
    assert.match(document.querySelector('.pf-consent-row').textContent, /当前模型服务商/);
    await fill(real, '#pf-major', '物理');
    document.querySelector('.pf-consent-row input').click(); await flush(real);
    assert.equal(writes.length, 0);
    await submit(real, '.pf-learning-form');
    assert.equal(writes[0].personalizationEnabled, true); assert.equal(writes[0].major, '物理');
    assert.equal('userId' in writes[0], false);
    await click(real, '个人资料'); profile = { ...profile, major: '光学' };
    await click(real, '学习档案');
    assert.equal(reads, 2); assert.equal(document.querySelector('#pf-major').value, '光学');
    assert.equal(document.querySelector('.pf-consent-row input').checked, true);
    document.querySelector('.pf-consent-row input').click(); await flush(real);
    await submit(real, '.pf-learning-form');
    assert.equal(writes[1].personalizationEnabled, false);
  } finally { ctx.close(); }
});
