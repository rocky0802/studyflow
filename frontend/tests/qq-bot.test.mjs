import assert from 'node:assert/strict';
import { test } from 'node:test';
import { readFile } from 'node:fs/promises';
import { setTimeout as wait } from 'node:timers/promises';
import { build } from 'esbuild';
import { parse, compileScript } from '@vue/compiler-sfc';
import { JSDOM } from 'jsdom';

const dom = new JSDOM('<!doctype html><body></body>', { url: 'http://localhost' });
for (const name of ['window', 'document', 'HTMLElement', 'Element', 'SVGElement', 'Node', 'localStorage']) globalThis[name] = dom.window[name];
window.HTMLDialogElement.prototype.showModal = function () { this.setAttribute('open', ''); };
window.HTMLDialogElement.prototype.close = function () { this.removeAttribute('open'); };
const bundle = await build({
  stdin: { contents: `export { default as messages } from './src/modules/qq-bot/views/BotMessagesView.vue';
    export { default as logs } from './src/modules/qq-bot/views/BotLogsView.vue';
    export { botTime, duration } from './src/modules/qq-bot/utils/format.ts';
    export { useQQBots } from './src/modules/qq-bot/composables/useQQBots.ts';
    export { createApp, h, nextTick } from 'vue';`, resolveDir: process.cwd() },
  bundle: true, write: false, platform: 'node', format: 'esm', mainFields: ['module', 'main'],
  alias: { '@': `${process.cwd()}/src`, vue: `${process.cwd()}/node_modules/vue/dist/vue.runtime.esm-bundler.js` },
  define: { 'import.meta.env': '{}', __VUE_OPTIONS_API__: 'true', __VUE_PROD_DEVTOOLS__: 'false', __VUE_PROD_HYDRATION_MISMATCH_DETAILS__: 'false' },
  plugins: [{ name: 'vue', setup(builder) {
    builder.onLoad({ filter: /\.vue$/ }, async ({ path }) => {
      const { descriptor } = parse(await readFile(path, 'utf8'), { filename: path });
      return { contents: compileScript(descriptor, { id: path, inlineTemplate: true }).content, loader: 'ts' };
    });
  } }]
});
const ui = await import(`data:text/javascript;base64,${Buffer.from(bundle.outputFiles[0].text).toString('base64')}`);
const before = '2026-03-01T16:00:00.123Z';
const base = { botId: 'a', createdAt: before };
const response = data => Response.json({ code: 200, data });
const flush = async () => { await wait(0); await ui.nextTick(); };
const find = selector => document.querySelector(selector);
async function click(target) {
  const element = typeof target === 'string' ? [...document.querySelectorAll('button')].find(b => b.textContent.trim() === target) : target;
  assert.ok(element && !element.disabled, `Enabled control: ${target}`);
  element.click(); await flush();
}
async function mount(t, kind, serve) {
  const host = document.createElement('div'); document.body.append(host);
  const state = { stats: 0 };
  t.mock.method(globalThis, 'fetch', async (url, options) => {
    if (url === '/api/bots') return response([{ id: 'a', name: '学习助手' }]);
    if (url === '/api/bots/statistics') { state.stats++; return response({ messageCount: state.stats }); }
    return serve(new URL(url, window.location.href), options);
  });
  const app = ui.createApp({ setup() {
    const { refresh, bots } = ui.useQQBots();
    return () => ui.h(ui[kind], { bots: bots.value, revision: 0, onSync: refresh, ...(kind === 'logs' ? { initialBot: 'a' } : {}) });
  } });
  t.after(() => { app.unmount(); host.remove(); });
  app.mount(host); await flush();
  return state;
}

test('Shanghai midnight and raw latency precision', () => {
  assert.equal(ui.botTime('2026-03-01T15:59:59Z'), '2026-03-01 23:59:59');
  assert.equal(ui.botTime(before), '2026-03-02 00:00:00');
  assert.deepEqual([5, 850, 14458, null].map(ui.duration), ['5 ms', '850 ms', '14.46 s', '暂无']);
});

test('message filters, details, pagination, batch confirmation and statistics reload', async t => {
  const items = ['1','2','3'].map(id => ({ ...base, id, content: `正文${id}`, direction: 'incoming', chatType: 'group',
    status: 'success', senderDisplayName: 'QQ 用户 · ****1234', responseTimeMs: 14458 }));
  let query, deleted;
  const state = await mount(t, 'messages', (url, options) => {
    if (url.pathname.endsWith('/1')) return response({ ...items[0], reply: '关联回答' });
    if (url.pathname.endsWith('/batch-delete')) {
      deleted = JSON.parse(options.body); items.splice(0, 2); return response({ deletedCount: 2 });
    }
    query = url.searchParams;
    const page = Number(query.get('page'));
    return response({ items: items.slice((page - 1) * 2, page * 2), page, pageSize: 2, total: items.length, before });
  });
  assert.equal(find('select'), null);
  assert.match(find('tbody').textContent, /学习助手.*群聊.*14.46 s/);
  await click(find('[title="查看详情"]'));
  assert.match(find('dialog[open]').textContent, /正文1.*关联回答/);
  await click('关闭'); await click('全部来源'); await click('群聊'); await wait(300);
  assert.equal(query.get('source'), 'group');
  await click('下一页'); assert.match(find('tbody').textContent, /正文3/);
  await click('上一页'); await click(find('thead input')); await click('删除所选 (2)');
  assert.match(find('dialog[open]').textContent, /不会撤回 QQ/); assert.equal(deleted, undefined);
  await click('确认删除');
  assert.deepEqual(deleted, { ids: ['1','2'] }); assert.equal(state.stats, 2);
  assert.match(find('.pagination').textContent, /共 1 条/); assert.equal(find('thead input').checked, false);
  assert.match(find('[role=status]').textContent, /已删除 2 条/);
});

test('a late auto-refresh cannot restore logs after a scoped clear', async t => {
  let tick, resolve, signal, action, count = 0;
  t.mock.method(window, 'setInterval', fn => { tick = fn; return 91; });
  const old = { ...base, id: 'old', category: 'GATEWAY_EVENT_RECEIVED', level: 'DEBUG', message: '旧日志' };
  const first = { items: [old], page: 1, pageSize: 12, total: 1, before, categories: [old.category] };
  const state = await mount(t, 'logs', (url, options) => {
    if (url.pathname === '/api/bots/logs/clear') { action = JSON.parse(options.body); return response({ deletedCount: 1 }); }
    count++;
    if (count === 2) { signal = options.signal; return new Promise(done => { resolve = done; }); }
    return response(action ? { ...first, items: [], total: 0 } : first);
  });
  assert.ok(find('td[title="GATEWAY_EVENT_RECEIVED"]'));
  await click(find('.auto-refresh input')); tick(); tick(); assert.equal(count, 2);
  await click('清空此机器人'); assert.equal(signal.aborted, true);
  assert.match(find('dialog[open]').textContent, /2026-03-02 00:00:00.123/);
  tick(); assert.equal(count, 2); await click('确认删除');
  assert.deepEqual(action, { scope: 'BOT', before, filter: { botId: 'a' } });
  resolve(response(first)); await flush();
  assert.equal(state.stats, 2); assert.equal(find('tbody tr'), null);
  assert.match(find('.pagination').textContent, /共 0 条/);
});
