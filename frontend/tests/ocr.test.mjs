import assert from 'node:assert/strict';
import { test } from 'node:test';
import { readFile } from 'node:fs/promises';
import { build } from 'esbuild';
import { parse, compileScript } from '@vue/compiler-sfc';
import { JSDOM } from 'jsdom';

const dom = new JSDOM('<!doctype html><html><body></body></html>', { url: 'http://localhost' });
for (const name of ['window', 'document', 'Document', 'HTMLElement', 'HTMLInputElement', 'HTMLTextAreaElement', 'Element', 'SVGElement', 'Node', 'localStorage', 'sessionStorage', 'history']) globalThis[name] = dom.window[name];
globalThis.getComputedStyle = dom.window.getComputedStyle.bind(dom.window);
globalThis.requestAnimationFrame = callback => setTimeout(() => callback(Date.now()), 0);
globalThis.cancelAnimationFrame = clearTimeout;
globalThis.ResizeObserver = class { observe() {} disconnect() {} };
window.confirm = () => true;
dom.window.HTMLDialogElement.prototype.showModal = function () { this.setAttribute('open', ''); };
dom.window.HTMLDialogElement.prototype.close = function () { this.removeAttribute('open'); };

const result = await build({
  stdin: { contents: `export * from './src/modules/ocr/utils/image.utils.ts';
    export * from './src/modules/ocr/utils/export.utils.ts';
    export * from './src/modules/ocr/utils/chat-handoff.ts';
    export * from './src/modules/ocr/api/ocr.api.ts';
    export * from './src/modules/ocr/composables/useOcrWorkspace.ts';
    export * from './src/modules/auth/stores/user.store.ts';
    export { createOcrSample } from './src/modules/ocr/mocks/ocr.sample.ts';
    export { default as OcrView } from './src/modules/ocr/views/OcrView.vue';
    export { default as OcrResultPanel } from './src/modules/ocr/components/OcrResultPanel.vue';
    export { default as OcrFormulaPreview } from './src/modules/ocr/components/OcrFormulaPreview.vue';
    export { createApp, h, nextTick, reactive } from 'vue';
    export { createPinia, setActivePinia } from 'pinia';
    export { createRouter, createMemoryHistory, RouterView } from 'vue-router';`, resolveDir: process.cwd() },
  bundle: true, write: false, platform: 'node', format: 'esm', mainFields: ['module', 'main'],
  alias: { '@': `${process.cwd()}/src`, vue: `${process.cwd()}/node_modules/vue/dist/vue.runtime.esm-bundler.js` },
  define: { 'import.meta.env': JSON.stringify({ DEV: true, VITE_OCR_DEMO: 'true', VITE_API_BASE_URL: '/api', VITE_PROFILE_MODE: 'api', VITE_AI_MODE: 'api' }), __VUE_OPTIONS_API__: 'true', __VUE_PROD_DEVTOOLS__: 'false', __VUE_PROD_HYDRATION_MISMATCH_DETAILS__: 'false' },
  plugins: [{ name: 'vue-ocr-test', setup(builder) {
    builder.onLoad({ filter: /\.vue$/ }, async args => { const source = await readFile(args.path, 'utf8'); const { descriptor } = parse(source, { filename: args.path }); return { contents: compileScript(descriptor, { id: args.path, inlineTemplate: true }).content, loader: 'ts' }; });
    builder.onLoad({ filter: /\.css$/ }, () => ({ contents: '', loader: 'js' }));
    builder.onLoad({ filter: /\.svg$/ }, async args => ({ contents: `export default ${JSON.stringify(`data:image/svg+xml,${encodeURIComponent(await readFile(args.path, 'utf8'))}`)}`, loader: 'js' }));
  } }]
});
const api = await import(`data:text/javascript;base64,${Buffer.from(result.outputFiles[0].text).toString('base64')}`);
const flush = async () => { for (let n = 0; n < 8; n++) { await Promise.resolve(); await api.nextTick(); } };
const response = (data, status = 200) => new Response(JSON.stringify({ code: status === 200 ? '0000' : String(status), data, message: status === 404 ? 'Not found' : undefined }), { status, headers: { 'Content-Type': 'application/json' } });
const nativeFetch = globalThis.fetch;
function identity() { localStorage.clear(); sessionStorage.clear(); localStorage.setItem('token', 'ocr-test-token'); }
function png(width = 64, height = 48, name = '课堂笔记.png') { const bytes = new Uint8Array(33); bytes.set([137,80,78,71,13,10,26,10]); const view = new DataView(bytes.buffer); view.setUint32(16, width); view.setUint32(20, height); return new File([bytes], name, { type: 'image/png' }); }
globalThis.createImageBitmap = async () => ({ width: 64, height: 48, close() {} });
const capabilities = { engines: [{ id: 'real-server-engine', name: '测试服务器引擎', type: 'OCR', available: true, supportedModes: ['GENERAL', 'TABLE'], supportedLanguages: ['zh-CN'], options: ['paragraphs'] }], languages: [{ id: 'zh-CN', name: '简体中文' }], maxFileSize: 20 * 1024 * 1024, maxPixels: 32e6, maxBatchSize: 20, maxConcurrency: 2, cancellation: true, history: true, resultEditing: true };
function serverTask(id, overrides = {}) { return { id, fileName: '课堂笔记.png', fileSize: 33, mode: 'GENERAL', engineId: 'real-server-engine', language: 'zh-CN', status: 'COMPLETED', createdAt: new Date().toISOString(), ...overrides }; }
async function mountWorkspace() {
  identity(); const pinia = api.createPinia(); api.setActivePinia(pinia); let workspace;
  const host = document.createElement('div'); document.body.append(host);
  const app = api.createApp({ setup() { workspace = api.useOcrWorkspace(); return () => api.h('div'); } }); app.use(pinia); app.mount(host); await flush();
  return { w: workspace, user: api.useUserStore(pinia), close() { app.unmount(); host.remove(); } };
}
const baseFetch = async path => path.includes('/capabilities') ? response(capabilities) : response({ items: [], total: 0, page: 1, pageSize: 10 });

test('real file signatures, size, dimensions and decoding are validated before preview', async () => {
  assert.equal(await api.imageSignature(png()), 'image/png');
  assert.equal(await api.imageSignature(new File(['fake-image'], 'fake.png')), undefined);
  await assert.rejects(api.validateImage(new File(['fake-image'], 'fake.png')), /真实格式/);
  await assert.rejects(api.validateImage(new File([await png().arrayBuffer()], 'fake.png', { type: 'image/jpeg' })), /真实格式/);
  await assert.rejects(api.validateImage(png(20000, 20000)), /像素过大/);
  await assert.rejects(api.validateImage(png(), { ...api.imageLimits, maxFileSize: 10 }), /超出/);
  let closed = false; globalThis.createImageBitmap = async () => ({ width: 64, height: 48, close() { closed = true; } });
  const image = await api.validateImage(png()); assert.equal(image.width, 64); assert.equal(closed, true);
  globalThis.createImageBitmap = async () => { throw new Error('decode failure'); };
  await assert.rejects(api.validateImage(png()), /损坏/);
  globalThis.createImageBitmap = async () => ({ width: 64, height: 48, close() {} });
});

test('CSV export neutralizes formula injection and correctly escapes quotes and delimiters', () => {
  for (const value of ['=SUM(A1:A2)', '  +cmd', '-2+3', '@SUM(1)', '\t=1', '\nword', '\uFEFF=1']) assert.ok(api.csvCell(value).startsWith('"\''), value);
  assert.equal(api.csvCell('中文,"换行\n内容'), '"中文,""换行\n内容"');
  const table = { id: 't', headerRows: 1, rows: [[{ text: '列名' }, { text: '值' }], [{ text: '=1' }, { text: '正常' }]] };
  assert.equal(api.tableCsv(table), '"列名","值"\r\n"\'=1","正常"');
  assert.match(api.tableMarkdown(table), /\| --- \| --- \|/);
});

test('chat handoff is one use, memory only, and scoped to the current token', () => {
  identity(); const key = api.prepareOcrChat('private learning text', 'chat-id');
  assert.deepEqual(api.consumeOcrChat(key), { content: 'private learning text', conversationId: 'chat-id' });
  assert.equal(api.consumeOcrChat(key), undefined);
  const second = api.prepareOcrChat('private'); localStorage.setItem('token', 'new-owner'); assert.equal(api.consumeOcrChat(second), undefined);
  assert.equal([...Array(localStorage.length)].map((_, i) => localStorage.getItem(localStorage.key(i))).some(value => value.includes('private')), false);
});

test('OCR API uses one API prefix, authentication, multipart and encoded task ids', async () => {
  identity(); const calls = [];
  globalThis.fetch = async (path, options) => { calls.push({ path, options }); return response({ id: 'file-1' }); };
  await api.ocrApi.upload(png(), new AbortController().signal);
  assert.equal(calls[0].path, '/api/ocr/files'); assert.ok(calls[0].options.body instanceof FormData);
  assert.equal(calls[0].options.headers.Authorization, 'Bearer ocr-test-token'); assert.equal(calls[0].options.headers['Content-Type'], undefined);
  await api.ocrApi.task('x/y'); assert.equal(calls[1].path, '/api/ocr/tasks/x%2Fy');
  await api.ocrApi.tasks({ keyword: '微积分 & 方程', mode: 'GENERAL', status: 'COMPLETED', date: '', page: 2 });
  assert.equal(new URL(calls[2].path, 'http://localhost').searchParams.get('keyword'), '微积分 & 方程');
});

test('missing backend leaves upload local and never fabricates recognition or engine availability', async () => {
  let uploads = 0; globalThis.fetch = async (path) => { if (path.endsWith('/files')) uploads++; return response(null, 404); };
  const ctx = await mountWorkspace();
  try { assert.match(ctx.w.serviceError.value, /尚未接入/); assert.equal(ctx.w.canRecognize.value, false); await ctx.w.addFiles([png()]); assert.equal(ctx.w.items.value.length, 1); assert.equal(ctx.w.current.value.task.status, 'PENDING'); await ctx.w.start(); assert.equal(uploads, 0); assert.equal(ctx.w.current.value.result, undefined); }
  finally { ctx.close(); }
});

test('column position belongs to one image and does not leak into the next task', async () => {
  const ratios = [];
  globalThis.fetch = async (path, options) => {
    if (path.endsWith('/capabilities')) return response(capabilities);
    if (path.endsWith('/files')) return response({ id: 'file-' + ratios.length });
    if (path.endsWith('/tasks') && options.method === 'POST') {
      ratios.push(JSON.parse(options.body).splitRatio);
      return response(serverTask('task-' + ratios.length));
    }
    if (path.endsWith('/result')) return response({ taskId: 'task-' + ratios.length, originalText: 'OCR' });
    return response({ items: [], total: 0 });
  };
  const ctx = await mountWorkspace();
  try {
    await ctx.w.addFiles([png(128, 64, 'book.png'), png(64, 64, 'notes.png')]);
    ctx.w.setEdit({ rotation: 0, splitRatio: 0.55 });
    await ctx.w.start(true);
    assert.deepEqual(ratios, [0.55, undefined]);
    ctx.w.setEdit({ rotation: 0 });
    assert.equal(ctx.w.current.value.stale, true);
    assert.equal(ctx.w.current.value.edit.splitRatio, undefined);
  } finally { ctx.close(); }
});

test('batch tasks run in queue order and originals remain distinct from corrected content', async () => {
  let files = 0, created = 0; const order = [];
  globalThis.fetch = async (path, options) => {
    if (path.endsWith('/capabilities')) return response(capabilities);
    if (path.endsWith('/files')) { order.push('upload'); return response({ id: `file-${++files}` }); }
    if (path.endsWith('/tasks') && options.method === 'POST') { const request = JSON.parse(options.body); order.push(request.fileId); return response(serverTask(`task-${++created}`)); }
    if (path.endsWith('/result')) return response({ taskId: `task-${created}`, originalText: '原始文字', tables: [{ id: 't', headerRows: 1, rows: [[{ text: '原始单元格' }]] }] });
    return response({ items: [], total: 0 });
  };
  const ctx = await mountWorkspace();
  try {
    await ctx.w.addFiles([png(64, 48, '一.png'), png(64, 48, '二.png')]); await ctx.w.start(true);
    assert.deepEqual(order, ['upload', 'file-1', 'upload', 'file-2']); assert.equal(created, 2);
    const item = ctx.w.current.value; ctx.w.editText('校对文字'); item.result.tables[0].rows[0][0].text = '修改';
    assert.equal(item.originalResult.originalText, '原始文字'); assert.equal(item.originalResult.tables[0].rows[0][0].text, '原始单元格'); assert.equal(item.dirty, true);
    ctx.w.settings.language = 'en'; await flush(); assert.equal(item.stale, true);
  } finally { ctx.close(); }
});

test('failed upload has retryable failure and does not invent a server task', async () => {
  globalThis.fetch = async (path) => path.endsWith('/files') ? response(null, 503) : baseFetch(path);
  const ctx = await mountWorkspace();
  try { await ctx.w.addFiles([png()]); await ctx.w.start(); assert.equal(ctx.w.current.value.task.status, 'FAILED'); assert.equal(ctx.w.current.value.task.id, ''); assert.ok(ctx.w.current.value.task.errorMessage); assert.equal(ctx.w.current.value.result, undefined); }
  finally { ctx.close(); }
});

test('logout clears previews, history and private OCR buffers', async () => {
  globalThis.fetch = baseFetch; const ctx = await mountWorkspace();
  try { ctx.user.updateProfile({ id: 'owner-a', username: 'student', email: 'a@example.test' }, false); await flush(); await ctx.w.addFiles([png()]); const preview = ctx.w.current.value.previewUrl; ctx.user.reset(); localStorage.removeItem('token'); await flush(); assert.equal(ctx.w.items.value.length, 0); assert.equal(ctx.w.history.value.length, 0); await assert.rejects(nativeFetch(preview)); }
  finally { ctx.close(); }
});

test('result editing, undo, original JSON and safe real formula rendering work in mounted Vue', async () => {
  identity(); const item = api.reactive(api.createOcrSample()); const host = document.createElement('div'); document.body.append(host);
  const app = api.createApp({ render: () => api.h(api.OcrResultPanel, { item, highlighted: '', saving: false, canSave: false, onText: value => item.text = value }) }); app.mount(host); await flush();
  try {
    const original = item.text; const field = host.querySelector('textarea'); field.value = '校对结果'; field.dispatchEvent(new window.Event('input', { bubbles: true })); await flush(); assert.equal(item.text, '校对结果'); assert.equal(item.result.originalText, original);
    host.querySelector('[aria-label="撤销"]').click(); await flush(); assert.equal(item.text, original);
    [...host.querySelectorAll('[role=tab]')].find(button => button.textContent === '结构化').click(); await flush(); assert.ok(host.querySelector('math'), 'KaTeX produces real MathML');
    const formula = host.querySelector('textarea'); formula.value = '\\badCommand{'; formula.dispatchEvent(new window.Event('input', { bubbles: true })); await flush(); assert.match(host.textContent, /公式解析失败/); assert.equal(formula.value, '\\badCommand{');
    [...host.querySelectorAll('[role=tab]')].find(button => button.textContent === '原始结果').click(); await flush(); assert.equal(host.querySelector('pre').textContent.includes('badCommand'), false);
  } finally { app.unmount(); host.remove(); }
});

test('OCR route view renders without runtime errors when backend is unavailable', async () => {
  identity(); globalThis.fetch = async () => response(null, 404);
  const pinia = api.createPinia(); api.setActivePinia(pinia);
  const router = api.createRouter({ history: api.createMemoryHistory(), routes: [{ path: '/ocr', component: api.OcrView }, { path: '/providers', component: { render: () => api.h('p', 'providers') } }] });
  await router.push('/ocr'); const errors = []; const host = document.createElement('div'); document.body.append(host);
  const app = api.createApp({ render: () => api.h(api.RouterView) }); app.config.errorHandler = cause => errors.push(cause.message); app.use(pinia); app.use(router); app.mount(host); await flush();
  try { assert.match(host.textContent, /OCR 智能识别/); assert.match(host.textContent, /尚未接入/); assert.equal(host.querySelectorAll('.ocr-mode-tabs [role=tab]').length, 6); assert.equal(host.querySelector('.ocr-start').disabled, true); assert.deepEqual(errors, []); }
  finally { app.unmount(); host.remove(); }
});
