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
dom.window.HTMLDialogElement.prototype.showModal = function () { this.setAttribute('open', ''); };
dom.window.HTMLDialogElement.prototype.close = function () { this.removeAttribute('open'); };

async function compile(mode) {
  const result = await build({
    stdin: { contents: `export { default as ProfileView } from './src/modules/profile/views/ProfileView.vue';
      export { default as WelcomeGreeting } from './src/modules/chat/components/WelcomeGreeting.vue';
      export { useUserStore } from './src/modules/auth/stores/user.store.ts';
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
  const router = api.createRouter({ history: api.createMemoryHistory(), routes: [{ path: '/profile', component: api.ProfileView }, { path: '/dashboard', component: { render: () => api.h('div', 'dashboard') } }, { path: '/login', component: { render: () => api.h('div', 'login') } }] });
  await router.push('/profile'); const host = document.createElement('div'); document.body.append(host);
  const errors = [];
  const app = api.createApp({ render: () => api.h('div', [api.h(api.RouterView), api.h(api.WelcomeGreeting)]) }); app.config.errorHandler = error => { errors.push(error.message); }; app.use(pinia); app.use(router); app.mount(host); await flush(api);
  return { host, router, user: api.useUserStore(pinia), learning: api.useLearningProfileStore(pinia), close() { app.unmount(); host.remove(); assert.deepEqual(errors, [], 'No component runtime errors'); } };
}
const button = (label, root = document) => [...root.querySelectorAll('button')].find(v => v.textContent.trim() === label);
async function click(api, label, root = document) { const target = button(label, root); assert.ok(target, `Button ${label}`); assert.equal(target.disabled, false, label); target.click(); await flush(api); }
async function fill(api, selector, value) { const input = document.querySelector(selector); assert.ok(input, selector); input.value = value; input.dispatchEvent(new dom.window.Event('input', { bubbles: true })); await flush(api); }
async function submit(api, selector) { document.querySelector(selector).dispatchEvent(new dom.window.Event('submit', { bubbles: true, cancelable: true })); await flush(api); }

test('profile renders five tabs, never invents statistics, validates and synchronizes identity', async () => {
  let fetches = 0; globalThis.fetch = async () => { fetches++; throw new Error('Preview must not call backend'); };
  const ctx = await mount(demo);
  try {
    assert.equal(document.querySelectorAll('[role=tab]').length, 5);
    assert.equal(document.querySelectorAll('.pf-stat-value').length, 4);
    assert.ok([...document.querySelectorAll('.pf-stat-value')].every(v => v.textContent.includes('暂无数据')));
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
    await click(demo, '第三方绑定'); await click(demo, '绑定 QQ'); await click(demo, '申请绑定码');
    assert.match(document.querySelector('dialog .pf-field-error').textContent, /需要账户管理后端/);
    assert.equal(document.querySelector('.pf-code-panel code'), null);
    document.querySelector('dialog[open]').dispatchEvent(new dom.window.Event('cancel', { cancelable: true })); await flush(demo);
    await click(demo, '数据管理'); await click(demo, '创建导出'); await submit(demo, '#pf-export-form');
    assert.match(document.querySelector('dialog .pf-field-error').textContent, /至少选择/);
    const option = document.querySelector('.pf-export-options input'); option.click(); await flush(demo); await submit(demo, '#pf-export-form');
    assert.match(document.querySelector('dialog .pf-field-error').textContent, /需要账户管理后端/);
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
    assert.equal(ctx.learning.tutoringContext, null, 'Preview cannot inject context into a real model');
    assert.equal(button('保存学习档案').disabled, true);
    await click(demo, '个人资料'); await click(demo, '学习档案');
    assert.equal(document.querySelector('#pf-school').value, '测试学校');
    assert.deepEqual([...ctx.learning.profile.learningGoals], []);
  } finally { ctx.close(); }
});

test('API adapter uses the existing /api prefix, multipart boundary and real HTTP authorization states', async () => {
  setupIdentity(); let request;
  globalThis.fetch = async (url, options) => { request = { url, options }; return { ok: true, status: 200, json: async () => ({ success: true, data: { id: '42', username: '服务器用户名', email: 'learner@example.test' } }) }; };
  await real.profileApi.update({ username: '服务器用户名', bio: '简介' });
  assert.equal(request.url, '/api/users/me'); assert.equal(request.options.method, 'PATCH'); assert.equal(request.options.headers.Authorization, 'Bearer test-only-session');
  const file = new File(['image'], 'avatar.png', { type: 'image/png' }); await real.profileApi.uploadAvatar(file);
  assert.equal(request.url, '/api/users/me/avatar'); assert.ok(request.options.body instanceof FormData); assert.equal(request.options.headers['Content-Type'], undefined);
  for (const [status, message] of [[401, '登录已过期'], [403, '没有执行此操作的权限']]) {
    globalThis.fetch = async () => ({ ok: false, status, json: async () => ({}) });
    await assert.rejects(real.profileApi.me(), error => error instanceof real.ApiError && error.status === status && error.message.includes(message));
  }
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
    ctx.learning.profile.personalizationEnabled = true; ctx.learning.profile.school = '不应传给模型'; ctx.learning.profile.learningDirections = ['Python'];
    assert.equal(ctx.learning.tutoringContext.school, undefined); assert.equal(ctx.learning.tutoringContext.email, undefined);
    ctx.learning.profile.personalizationEnabled = false; assert.equal(ctx.learning.tutoringContext, null);
  } finally { ctx.close(); }
});
