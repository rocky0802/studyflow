// Isolated H2 and remote-provider fixture. OCR_PYTHON opts into real loopback CPU inference.
import assert from 'node:assert/strict';
import { spawn } from 'node:child_process';
import { randomBytes, randomUUID } from 'node:crypto';
import { createServer } from 'node:http';
import { mkdtemp, readFile, readdir, realpath, rm, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { setTimeout as delay } from 'node:timers/promises';
import { fileURLToPath, pathToFileURL } from 'node:url';

const root = fileURLToPath(new URL('../../', import.meta.url));
const tempRoot = await realpath(tmpdir());
const work = await mkdtemp(join(tempRoot, 'studyflow-ocr-'));
const image = join(work, 'ocr-known.png');
let png;
const children = [];
const requests = [];
const assistantRequests = [];
let probeFailure;
let reply = 'SF 64291';
let stalled = false;
let probeReply;
let fixtureError;
const fixture = createServer(async (req, res) => {
  try {
    assert.equal(req.method, 'POST');
    assert.equal(req.url, '/v1/chat/completions');
    const buffers = [];
    for await (const chunk of req) buffers.push(chunk);
    const body = JSON.parse(Buffer.concat(buffers));
    if (body.model === 'fixture-chat') {
      const material = body.messages.findLast(m => m.role === 'user').content;
      assert.equal(typeof material, 'string');
      assert.match(material, /<ocr_material>\s*SF 64291\s*<\/ocr_material>/);
      assistantRequests.push(material);
      const content = `Transport fixture ${assistantRequests.length}`;
      if (body.stream) {
        res.setHeader('Content-Type','text/event-stream');
        res.end(`data: ${JSON.stringify({choices:[{index:0,delta:{content},finish_reason:null}]})}\n\ndata: {"choices":[{"index":0,"delta":{},"finish_reason":"stop"}]}\n\ndata: [DONE]\n\n`);
      } else {
        res.setHeader('Content-Type','application/json');
        res.end(JSON.stringify({choices:[{message:{content},finish_reason:'stop'}]}));
      }
      return;
    }
    assert.deepEqual(Object.keys(body).sort(), ['messages', 'model', 'stream']);
    assert.equal(body.stream, false);
    assert.equal(body.messages.length, 1);
    assert.equal(body.messages[0].role, 'user');
    assert.match(body.messages[0].content[0].image_url.url, /^data:image\/png;base64,/);
    const imageBytes = Buffer.from(body.messages[0].content[0].image_url.url.split(',')[1], 'base64');
    const probe = probeReply;
    if (probeFailure) {
      res.writeHead(probeFailure.status, {'Content-Type':'application/json'}).end(JSON.stringify({error:{code:probeFailure.code}}));
      return;
    }
    if (probe) assert.deepEqual(imageBytes.subarray(0, 8), png.subarray(0, 8));
    else assert.deepEqual(imageBytes, png);
    requests.push({ model: body.model, prompt: body.messages[0].content[1].text });
    if (stalled) return;
    if (req.headers.authorization !== 'Bearer ocr-fixture') { res.writeHead(401).end(); return; }
    res.setHeader('Content-Type', 'application/json');
    res.end(JSON.stringify({ choices: [{ message: { content: probe ? await probe : reply }, finish_reason: 'stop' }] }));
  } catch (error) { fixtureError = error; res.writeHead(500).end(); }
});
async function listen(server) {
  await new Promise((resolve, reject) => server.once('error', reject).listen(0, '127.0.0.1', resolve));
  return server.address().port;
}
async function freePort() {
  const server = createServer(); const port = await listen(server); await new Promise(resolve => server.close(resolve)); return port;
}
function launch(exe, args, cwd, env) {
  const child = spawn(exe, args, { cwd, env, windowsHide: true, stdio: ['ignore', 'pipe', 'pipe'] });
  children.push(child);
  child.output = '';
  for (const pipe of [child.stdout, child.stderr]) pipe.on('data', chunk => { child.output = (child.output + chunk).slice(-4000); });
  child.on('error', error => { child.output += String(error); });
  return child;
}
async function until(check, label, ms = 20_000) {
  const deadline = Date.now() + ms;
  do { const result = await check(); if (result) return result; await delay(150); } while (Date.now() < deadline);
  throw new Error(`Timed out: ${label}`);
}
let socket;
try {
  const upstream = `http://127.0.0.1:${await listen(fixture)}`;
  const localPort = process.env.OCR_PYTHON ? await freePort() : 0;
  if (localPort) {
    const worker = launch(process.env.OCR_PYTHON, ['-m', 'uvicorn', 'app:app', '--host', '127.0.0.1', '--port', String(localPort)], join(root, 'services', 'ocr-service'));
    await until(() => {
      if (worker.exitCode != null) throw new Error('RapidOCR exited during startup');
      return fetch(`http://127.0.0.1:${localPort}/health`).then(r => r.json()).then(v => v.selfTest).catch(() => false);
    }, 'RapidOCR self-test', 45000);
  }
  const backendPort = await freePort();
  let frontendPort;
  do { frontendPort = await freePort(); } while (frontendPort === backendPort);
  const origin = `http://127.0.0.1:${frontendPort}`;
  const target = `http://127.0.0.1:${backendPort}`;
  const h2 = process.env.H2_JAR || join(root, 'backend/.m2/repository/com/h2database/h2/2.2.224/h2-2.2.224.jar');
  const notesSchema = join(work, 'notes-h2.sql');
  const notesMigration = await readFile(join(root, 'backend/src/main/resources/db/migration/V6__notes_module.sql'), 'utf8');
  await writeFile(notesSchema, notesMigration.replace(' STORED', ''));
  const workspaceSchema = ['V23__learning_workspace.sql','V42__learning_suggestion_todos.sql','V43__learning_suggestion_data_version.sql','V48__learning_plans.sql']
    .map(name => pathToFileURL(join(root, 'backend/src/main/resources/db/migration',name)).href).join(',');
  const javaEntry = process.env.OCR_TEST_CLASSPATH
    ? ['-cp', process.env.OCR_TEST_CLASSPATH, 'com.studyflow.StudyflowApplication']
    : [`-Dloader.path=${h2}`, '-cp', join(root, 'backend/target/studyflow-backend-0.0.1-SNAPSHOT.jar'),
      'org.springframework.boot.loader.launch.PropertiesLauncher'];
  launch(process.env.JAVA_BIN || 'java', [...javaEntry, '--server.address=127.0.0.1', `--server.port=${backendPort}`,
    '--studyflow.server.tomcat-nio2=true', '--spring.config.import=', '--spring.flyway.enabled=false',
    '--spring.datasource.url=jdbc:h2:mem:ocr;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE',
    '--spring.datasource.driver-class-name=org.h2.Driver', '--spring.datasource.username=sa', '--spring.datasource.password=',
    '--spring.sql.init.mode=always', `--spring.sql.init.schema-locations=classpath:schema-h2.sql,${pathToFileURL(notesSchema).href},${workspaceSchema}`, '--spring.mail.host=', '--QDRANT_URL=',
    `--studyflow.ocr.local-port=${localPort}`, '--studyflow.ocr.attempt-ms=15000',
    `--studyflow.frontend-url=${origin}`, `--studyflow.allowed-origins=${origin}`, `--studyflow.ai.allowed-origins=${upstream}`,
    `--studyflow.ai.encryption-key=${randomBytes(32).toString('base64')}`], work);
  const healthy = url => fetch(`${url}/api/health`).then(r => r.json()).then(r => r.status === 'UP').catch(() => false);
  await until(() => healthy(target), 'backend/DB health', 50_000);
  launch(process.execPath, ['node_modules/vite/bin/vite.js', '--host', '127.0.0.1', '--port', `${frontendPort}`, '--strictPort'], join(root, 'frontend'),
    { ...process.env, VITE_BACKEND_URL: target, VITE_API_BASE_URL: '/api', VITE_NOTES_MOCK: 'false' });
  await until(() => healthy(origin), 'Vite proxy health');
  async function api(path, { token, method = 'GET', data, key, bytes, status = 200, text } = {}) {
    const response = await fetch(`${origin}/api${path}`, { method, signal: AbortSignal.timeout(10000), headers: {
      ...(token && { Authorization: `Bearer ${token}` }), ...(key && { 'Idempotency-Key': key }),
      ...(bytes ? { 'Content-Type': 'application/octet-stream' } : data && { 'Content-Type': 'application/json' })
    }, body: bytes || (data && JSON.stringify(data)) });
    const raw = await response.text();
    assert.equal(response.status, status, `${method} ${path}: ${response.ok ? '' : raw}`);
    if (text || !raw) return text ? raw : undefined;
    const envelope = JSON.parse(raw);
    return envelope.data ?? envelope;
  }
  async function account() {
    const credentials = { email: `${randomUUID()}@example.test`, password: 'Local-Ocr+2026' };
    await api('/auth/register', { method: 'POST', status: 201, data: { ...credentials, username: 'OCR Browser' } });
    return api('/auth/login', { method: 'POST', data: credentials });
  }
  let { token, user } = await account();
  const other = (await account()).token;
  const caps = () => api('/ocr/capabilities', { token });
  await api('/ocr/history', {status:401});
  assert.equal((await caps()).available, Boolean(localPort));
  const provider = async (key, name) => api('/ai/providers', { token, method: 'POST', data: {
    name, providerType: 'custom', baseUrl: `${upstream}/v1`, apiKey: key, endpointType: 'openai-chat-completions', enabled: true, timeoutMs: 2000
  } });
  const good = await provider('ocr-fixture', 'Loopback OCR Fixture');
  const bad = await provider('wrong-local-fixture-key', 'Loopback 401 Fixture');
  const knownId = 'deepseek-ai/DeepSeek-OCR';
  const model = async (providerId, modelId, displayName) => (await api('/ai/models', { token, method: 'POST', data: {
    providerId, modelId, displayName, modelType: 'CHAT', enabled: true, supportsVision: true
  } })).id;
  const nativeId = await model(good.id, knownId, 'DeepSeek OCR Fixture');
  const visionId = await model(good.id, 'fixture-vision', 'Vision OCR Fixture');
  const badId = await model(bad.id, 'fixture-auth-failure', '401 OCR Fixture');
  const chatModel = await api('/ai/models', {token, method:'POST', data:{ providerId:good.id, modelId:'fixture-chat', displayName:'OCR Assistant Fixture', modelType:'CHAT', enabled:true, supportsStreaming:true }});
  const { engines, formats, maxFileSize, outputFormats } = await caps();
  const native = engines.find(e => e.id === nativeId);
  assert.equal(engines.find(e => e.id === chatModel.id)?.available, false);
  assert.equal(native.status, 'UNVERIFIED');
  assert.equal(native.available, true);
  assert.deepEqual(new Set(native.supportedModes), new Set(['GENERAL', 'HANDWRITING', 'DOCUMENT']));
  console.log('Capability snapshot', JSON.stringify({ available: true, formats, maxFileSize, outputFormats,
    engine: { modelId: native.modelId, status: native.status, providerName: native.providerName, modes: native.supportedModes, verification: native.verification } }));

  launch(process.env.CHROME_BIN || 'C:/Program Files/Google/Chrome/Application/chrome.exe', [
    '--headless=new', '--no-first-run', '--disable-background-networking', '--remote-debugging-port=0', `--user-data-dir=${join(work, 'chrome')}`, 'about:blank'
  ], work);
  const debugPort = await until(() => readFile(join(work, 'chrome/DevToolsActivePort'), 'utf8').then(s => +s.split('\n')[0]).catch(() => 0), 'Chrome DevTools');
  const targets = await fetch(`http://127.0.0.1:${debugPort}/json/list`).then(r => r.json());
  socket = new WebSocket(targets.find(t => t.type === 'page').webSocketDebuggerUrl);
  await new Promise((resolve, reject) => { socket.onopen = resolve; socket.onerror = reject; });
  let seq = 0;
  const pending = new Map();
  function send(method, params = {}) {
    const id = ++seq;
    return new Promise((resolve, reject) => {
      pending.set(id, msg => msg.error ? reject(new Error(msg.error.message)) : resolve(msg.result));
      socket.send(JSON.stringify({ id, method, params }));
    });
  }
  const dialogs = [];
  const failedResponses = [];
  socket.onmessage = ({ data }) => {
    const msg = JSON.parse(data);
    if (msg.method === 'Page.javascriptDialogOpening') {
      dialogs.push(msg.params.message);
      void send('Page.handleJavaScriptDialog', { accept: true });
    }
    if (msg.method === 'Network.responseReceived') {
      const { status, url } = msg.params.response;
      if (status >= 400 && url.startsWith(`${origin}/api/`)) failedResponses.push([status, new URL(url).pathname]);
    }
    pending.get(msg.id)?.(msg); pending.delete(msg.id);
  };
  async function evalPage(expression) {
    const { exceptionDetails, result } = await send('Runtime.evaluate', { expression, returnByValue: true, userGesture: true });
    if (exceptionDetails) throw new Error(exceptionDetails.text);
    return result.value;
  }
  const wait = (expression, label) => until(() => evalPage(expression), label || expression);
  const click = selector => wait(`(() => { const el = document.querySelector(${JSON.stringify(selector)}); if (!el || el.disabled) return false; el.click(); return true; })()`);
  const select = (index, value) => wait(`(() => {
    const el = document.querySelector('.ocr-parameter-bar label:nth-of-type(${index}) select');
    if (!el || el.disabled || ![...el.options].some(o => o.value === ${JSON.stringify(value)} && !o.disabled)) return false;
    el.value = ${JSON.stringify(value)}; el.dispatchEvent(new Event('change', {bubbles:true})); return true;
  })()`, `parameter ${index}: ${value}`);
  const byText = (selector, label) => wait(`(() => {
    const el = [...document.querySelectorAll(${JSON.stringify(selector)})].find(e => e.textContent.trim() === ${JSON.stringify(label)} && !e.disabled && e.offsetWidth);
    if (!el) return false; el.click(); return true;
  })()`);
  await send('Page.enable');
  await send('DOM.enable');
  await send('Network.enable');
  await send('Emulation.setDeviceMetricsOverride', { width: 1440, height: 1000, mobile: false, deviceScaleFactor: 1 });
  await send('Page.addScriptToEvaluateOnNewDocument', { source: `if (location.origin === ${JSON.stringify(origin)}) {
    localStorage.setItem('token', ${JSON.stringify(token)}); sessionStorage.setItem('studyflow.user.id', ${JSON.stringify(String(user.id))});
  }` });
  await send('Page.navigate', { url: `${origin}/ocr` });
  const picker = `document.querySelector('.ocr-parameter-bar label:nth-of-type(2) select')`;
  await wait(`${picker}?.options.length >= 3`, 'engine options');
  const sourceImage = await evalPage(`(() => {
    const canvas = document.createElement('canvas'); canvas.width = 600; canvas.height = 180;
    const ctx = canvas.getContext('2d'); ctx.fillStyle = 'white'; ctx.fillRect(0,0,600,180);
    ctx.fillStyle = 'black'; ctx.font = '56px sans-serif'; ctx.fillText('SF 64291',35,100);
    return canvas.toDataURL();
  })()`);
  png = Buffer.from(sourceImage.split(',')[1], 'base64');
  await writeFile(image, png);
  await evalPage(`{ const e = ${picker}; e.value = ${JSON.stringify(nativeId)}; e.dispatchEvent(new Event('change', { bubbles: true })); }`);
  await wait(`${picker}?.selectedOptions[0]?.textContent.includes('\u672a\u9a8c\u8bc1')`, 'unverified option');
  const { root: dom } = await send('DOM.getDocument');
  const { nodeId } = await send('DOM.querySelector', { nodeId: dom.nodeId, selector: 'input[type=file][multiple]' });
  assert(nodeId);
  await send('DOM.setFileInputFiles', { nodeId, files: [image] });
  await wait(`document.querySelector('.ocr-image-clip img')?.naturalWidth > 0`, 'image preview');
  await click('.ocr-start');
  const editor = `document.querySelector('.ocr-result-textarea')`;
  try { await wait(`${editor}?.value === 'SF 64291' || document.querySelector('.ocr-queue-status .failure')`, 'fixture result visible');
    assert.equal(await evalPage(`${editor}?.value`), 'SF 64291'); }
  catch (error) {
    const status = await evalPage(`({ alert: document.querySelector('.ocr-alert.error')?.textContent,
      queue: document.querySelector('.ocr-queue-item')?.textContent, text: ${editor}?.value })`);
    const { items } = await api('/ocr/history', { token });
    throw new Error(`Browser OCR: ${JSON.stringify({ status, tasks: items.map(t => [t.status, t.errorCode, t.errorMessage]), receivedRequests: requests.length, dialogs })}`, { cause: error });
  }
  assert(dialogs.some(d => d.includes('Loopback OCR Fixture') && d.includes(knownId)));
  assert.deepEqual(requests[0], { model: knownId, prompt: 'Free OCR.' });
  const history = () => api('/ocr/history', { token });
  const first = (await history()).items[0];
  assert.equal(first.status, 'COMPLETED');
  assert.equal(first.engineId, nativeId);
  assert.equal((await caps()).engines.find(e => e.id === nativeId).status, 'UNVERIFIED');
  await evalPage('window.__ocrBeforeReload = true');
  await send('Page.reload');
  await until(() => evalPage("document.readyState === 'complete' && !window.__ocrBeforeReload").catch(() => false), 'new document after reload');
  await click('.ocr-history-file');
  await wait(`${editor}?.value === 'SF 64291'`, 'result from database after reload');
  await byText('.ocr-result-tabs button', '原始结果');
  await wait(`document.querySelector('.ocr-raw')?.textContent === 'SF 64291'`, 'raw output');
  await byText('.ocr-result-tabs button', '纯文本');
  await byText('.ocr-result-actions button','保存为笔记');
  await wait(`document.querySelector('.ocr-integration-dialog[open] button[type=submit]')?.disabled === false`, 'note dialog loaded');
  await evalPage(`{ const field = document.querySelector('.ocr-integration-dialog input'); field.value='modified'; field.dispatchEvent(new Event('input')); }`);
  await send('Input.dispatchKeyEvent',{type:'keyDown',key:'Escape',code:'Escape',windowsVirtualKeyCode:27});
  await send('Input.dispatchKeyEvent',{type:'keyUp',key:'Escape',code:'Escape',windowsVirtualKeyCode:27});
  await wait(`!document.querySelector('.ocr-integration-dialog[open]')`, 'escape closes after confirmation');
  assert(dialogs.some(d => d.includes('未保存')));
  const instructions = ['纠正明显', '整理段落', '仅去除', '提取核心', '结构清晰的课堂笔记', '学习摘要', '复习提纲', '公式的变量', '生成复习题', '可直接编辑的 Markdown'];
  for (const [index, expected] of instructions.entries()) {
    await click(`.ocr-ai-actions button:nth-child(${index+1})`);
    if (!index) {
      await click('.ocr-ai-panel .model-selector');
      await wait(`(() => {const b=[...document.querySelectorAll('.ocr-ai-panel .model-option')].find(e=>e.textContent.includes('OCR Assistant Fixture')); if(!b)return false;b.click();return true})()`, 'assistant fixture option');
    }
    await click('.ocr-ai-panel .ocr-modal-actions .primary');
    await wait(`document.querySelector('.ocr-ai-output')?.textContent.includes('Transport fixture ${index+1}') || document.querySelector('.ocr-ai-panel [role=alert]')`, 'assistant transport');
    assert.equal(await evalPage(`document.querySelector('.ocr-ai-panel [role=alert]')?.textContent`), undefined);
    assert(assistantRequests[index]?.includes(expected), `instruction ${index}`);
    await wait(`!!document.querySelector('.ocr-ai-panel .ocr-modal-actions .primary')`, 'assistant finished');
  }
  assert.equal(new Set(assistantRequests).size, 10);
  await click('.ocr-ai-panel header .ocr-icon-button');
  console.log('Assistant: 10 distinct user prompts via Spring chat and local response fixture, not real AI output');
  await byText('button', '\u4fdd\u5b58\u4e3a\u7b14\u8bb0');
  await click('.ocr-integration-dialog[open] button[type=submit]');
  try {
    await wait(`!!document.querySelector('.ocr-integration-dialog[open] a[href^="/notes/"]')`, 'saved note');
  } catch (error) {
    throw new Error(`Note dialog: ${await evalPage(`document.querySelector('.ocr-integration-dialog[open]')?.textContent`)}; HTTP: ${JSON.stringify(failedResponses)}`, { cause: error });
  }
  const notePath = await evalPage(`document.querySelector('.ocr-integration-dialog[open] a[href^="/notes/"]').getAttribute('href')`);
  const note = await api(notePath, { token });
  assert.equal(note.content, 'SF 64291');
  assert.equal(note.sourceId, first.id);
  await api(`/ocr/tasks/${first.id}?deleteSource=true`, {token,method:'DELETE',status:409});
  await click('.ocr-integration-dialog[open] header button');
  const base = await api('/knowledge-bases', { token, method: 'POST', data: { name: 'OCR Browser Fixture', embeddingModelId: '' } });
  await byText('button', '\u52a0\u5165\u77e5\u8bc6\u5e93');
  const basePicker = `document.querySelector('.ocr-integration-dialog[open] select')`;
  await wait(`${basePicker}?.options.length > 1`, 'knowledge base option');
  await evalPage(`{ const e = ${basePicker}; e.value = ${JSON.stringify(base.id)}; e.dispatchEvent(new Event('change', { bubbles: true })); }`);
  await click('.ocr-integration-dialog[open] button[type=submit]');
  await wait(`!!document.querySelector('.ocr-integration-dialog[open] a[href^="/knowledge/"]')`, 'OCR knowledge upload confirmation');
  const document = await until(async () => {
    const rows = await api(`/knowledge-bases/${base.id}/documents`, { token });
    return rows.items.find(d => d.sourceId === first.id);
  }, 'OCR knowledge document with source');
  assert.equal(document.sourceType, 'OCR');
  assert.notEqual(document.status, 'READY');
  await until(async () => {
    const state = await api(`/knowledge-documents/${document.id}`, { token });
    if (state.status === 'FAILED') throw new Error(state.errorMessage);
    return state.status === 'PARSED' && state.chunkCount > 0;
  }, 'OCR knowledge document parsed without index');
  await click('.ocr-integration-dialog[open] header button');
  await byText('button', '\u53d1\u9001\u81f3 AI');
  await click('.ocr-integration-dialog[open] button[type=submit]');
  await wait(`location.pathname === '/chat' && [...document.querySelectorAll('textarea,[contenteditable=true]')].some(e => (e.value || e.textContent).includes('SF 64291'))`, 'OCR draft in chat');
  console.log('Browser: unverified engine, consent, real PNG preview and upload, rendered fixture result, history reload, persisted note, knowledge parsed without index, chat draft');

  await api(`/ocr/tasks/${first.id}`, { token: other, status: 404 });
  await api(`/ocr/files/${first.fileId}`, { token: other, status: 404 });
  assert.equal((await api('/ocr/history', { token: other })).total, 0);
  const submit = async (mode, engineId, status = 200) => api('/ocr/tasks', { token, method: 'POST', key: randomUUID(), status, data: {
    fileId: first.fileId, engineId, mode, language: 'auto', options: [], range: 'IMAGE', consent: true, revision: (await caps()).engines.find(e => e.id === engineId).revision
  } });
  const result = id => api(`/ocr/tasks/${id}/result`, { token });
  const finish = (id, status) => until(async () => {
    const task = await api(`/ocr/tasks/${id}`, { token });
    if (['FAILED', 'COMPLETED', 'CANCELED'].includes(task.status)) { assert.equal(task.status, status, task.errorMessage); return task; }
  }, `task ${status}`);
  await api(`/ocr/tasks/${first.id}/result`, { token, method: 'PATCH', data: { version: (await result(first.id)).version, editedText: 'ocr-edited-fixture' } });
  assert.equal((await api(`/ocr/history?keyword=ocr-edited-fixture&engineId=${nativeId}`, { token })).total, 1);
  assert.equal(await api(`/ocr/tasks/${first.id}/export?format=txt`, { token, text: true }), 'ocr-edited-fixture');
  await submit('FORMULA', nativeId, 422);
  for (const [mode, id, content, check] of [
    ['HANDWRITING', nativeId, '## Fixture notes', r => r.markdown === '## Fixture notes'],
    ['DOCUMENT', nativeId, '# Fixture document', r => r.markdown === '# Fixture document'],
    ['FORMULA', visionId, JSON.stringify({ text: 'x=2', formulas: [{ latex: 'x=2', displayMode: true }] }), r => r.formulas[0].latex === 'x=2'],
    ['TABLE', visionId, JSON.stringify({ text: 'Unit', tables: [{ headerRows: 1, rows: [[{ text: 'Unit' }], [{ text: '42' }]] }] }), r => r.tables[0].rows[1][0].text === '42'],
    ['QUESTION', visionId, JSON.stringify({ text: 'Q', questions: [{ number: '1', stem: 'Q' }] }), r => r.questions[0].stem === 'Q' && !('answer' in r.questions[0])]
  ]) {
    reply = content;
    const task = await submit(mode, id);
    await finish(task.id, 'COMPLETED');
    assert(check(await result(task.id)), mode);
    assert.equal(requests.at(-1).model, id === visionId ? 'fixture-vision' : knownId);
    console.log(`Loopback fixture only: ${mode} transport, parsing and H2 result`);
  }
  let task = await submit('GENERAL', badId);
  assert.equal((await finish(task.id, 'FAILED')).errorCode, 'UPSTREAM_HTTP_401');
  task = await api(`/ocr/tasks/${task.id}/retry`, { token, method: 'POST', key: randomUUID(), data: { consent: true } });
  assert.equal((await finish(task.id, 'FAILED')).errorCode, 'UPSTREAM_HTTP_401');
  stalled = true;
  task = await submit('GENERAL', nativeId);
  assert.equal((await finish(task.id, 'FAILED')).errorCode, 'TIMEOUT');
  const before = requests.length;
  task = await submit('GENERAL', nativeId);
  await until(() => requests.length > before, 'cancelable in-flight request');
  await api(`/ocr/tasks/${task.id}/cancel`, { token, method: 'POST' });
  await finish(task.id, 'CANCELED');
  await send('Page.navigate', { url: `${origin}/ocr` });
  async function openResult(text) {
    await wait(`(() => {
      const row = [...document.querySelectorAll('.ocr-history-table tr')].find(r => r.textContent.includes(${JSON.stringify(text)}));
      const button = row?.querySelector('.ocr-history-file'); if (!button) return false; button.click(); return true;
    })()`, `history row ${text}`);
  }
  await openResult('\u6587\u6863\u8bc6\u522b');
  await wait(`${editor}?.value === '# Fixture document'`, 'document Markdown source');
  await byText('[role=tab]', 'Markdown');
  await byText('button', '\u6e32\u67d3\u9884\u89c8');
  await wait(`document.querySelector('.ocr-markdown-preview h1')?.textContent === 'Fixture document'`, 'document Markdown heading');
  await openResult('\u6570\u5b66\u516c\u5f0f');
  await wait(`${editor}?.value === 'x=2'`, 'formula result');
  await byText('[role=tab]', '\u7ed3\u6784\u5316');
  await wait(`!!document.querySelector('.ocr-formula-preview math')`, 'formula MathML');
  await openResult('\u8868\u683c\u8bc6\u522b');
  await wait(`${editor}?.value === 'Unit'`, 'table result');
  await byText('[role=tab]', '\u7ed3\u6784\u5316');
  await wait(`document.querySelector('.ocr-structured-table td input')?.value === '42'`, 'structured table cell');
  console.log('Browser: rendered Markdown heading, MathML formula and structured table');
  stalled = false;
  const verification = async () => (await caps()).engines.find(e => e.id === visionId);
  const startProbe = async () => api(`/ocr/engines/${visionId}/test`, { token, method: 'POST', key: randomUUID(), data: {
    profile: 'VISION', mode: 'GENERAL', language: 'en', consent: true, revision: (await verification()).revision
  } });
  probeReply = Promise.resolve('wrong fixture reply');
  assert.equal((await finish((await startProbe()).id, 'FAILED')).errorCode, 'OCR_PROBE_MISMATCH');
  assert.equal((await verification()).verification.GENERAL.en, 'TEST_FAILED');
  let resolveProbe;
  probeReply = new Promise(resolve => { resolveProbe = resolve; });
  const probe = await startProbe();
  assert.equal((await verification()).verification.GENERAL.en, 'TESTING');
  resolveProbe(`Sample ${probe.id.slice(0, 8).toUpperCase()}`);
  await finish(probe.id, 'COMPLETED');
  probeReply = null;
  assert.equal((await verification()).verification.GENERAL.en, 'VERIFIED');
  assert.equal((await verification()).verification.GENERAL.zh, 'UNVERIFIED');
  assert.equal((await verification()).verification.TABLE.en, 'UNVERIFIED');
  console.log('HTTP: isolated probe mismatch, then matching fixture, without verifying unrelated modes/languages');
  const previousRevision = (await verification()).revision;
  await api(`/ai/models/${visionId}`, { token, method: 'PUT', data: {
    providerId: good.id, modelId: 'fixture-vision', displayName: 'Updated OCR Fixture', modelType: 'CHAT', enabled: true, supportsVision: true
  } });
  assert.notEqual((await verification()).revision, previousRevision);
  assert.equal((await verification()).verification.GENERAL.en, 'UNVERIFIED');
  await api('/ocr/tasks', { token, method: 'POST', key: randomUUID(), status: 409, data: {
    fileId: first.fileId, engineId: visionId, mode: 'GENERAL', language: 'auto', options: [], range: 'IMAGE', consent: true, revision: previousRevision
  } });
  await evalPage("window.dispatchEvent(new Event('focus'))");
  await wait(`Array.from(${picker}?.options ?? []).some(e => e.textContent.includes('Updated OCR Fixture'))`, 'OCR options refresh without reload');
  const { total } = await history();
  assert.equal(total, 10);
  assert.equal((await api('/users/me/statistics', { token })).totalOcrRecords, 1);
  assert.equal((await api('/users/me/statistics', { token: other })).totalOcrRecords, 0);
  await send('Page.navigate', { url: `${origin}/profile` });
  await wait(`Array.from(document.querySelectorAll('.pf-stat')).some(e => e.querySelector('.pf-stat-label')?.textContent === 'OCR \u8bc6\u522b\u8bb0\u5f55' && e.querySelector('strong')?.textContent === '1')`, 'OCR successful file count');
  if (localPort) {
    ({ token, user } = await account());
    await send('Page.addScriptToEvaluateOnNewDocument', { source: `if (location.origin === ${JSON.stringify(origin)}) {
      localStorage.setItem('token', ${JSON.stringify(token)}); sessionStorage.setItem('studyflow.user.id', ${JSON.stringify(String(user.id))});
    }` });
    await send('Page.navigate', { url: `${origin}/ocr` });
    await wait(`${picker}?.value === 'pp-ocrv6-small'`, 'local engine');
    await evalPage(`{ const e = ${picker}; e.value = 'pp-ocrv6-small'; e.dispatchEvent(new Event('change', { bubbles: true })); }`);
    assert.equal(await evalPage(`document.querySelector('.ocr-parameter-bar select').value`), 'zh-en');
    assert(await evalPage(`document.querySelector('.ocr-start').disabled && !!document.querySelector('input[capture=environment]')`));
    await click('.ocr-probe');
    await wait(`['已验证','检测失败'].includes(document.querySelector('.ocr-mode-tabs em')?.textContent)`, 'local probe finished');
    assert.equal(await evalPage(`document.querySelector('.ocr-mode-tabs em').textContent`), '已验证', await evalPage(`document.querySelector('.ocr-service-notice').textContent`));
    assert.equal((await history()).total, 0);
    assert.equal((await caps()).engines[0].verification.GENERAL['zh-en'], 'VERIFIED');
    await byText('.ocr-mode-tabs strong','数学公式');
    await wait(`document.querySelector('.ocr-mode-tabs [aria-selected=true] em')?.textContent === '不支持'`, 'unsupported mode');
    await byText('.ocr-mode-tabs strong','通用文字');
    await evalPage(`{
      const canvas = document.createElement('canvas'); canvas.width=1100; canvas.height=350;
      const ctx=canvas.getContext('2d'); ctx.fillStyle='white'; ctx.fillRect(0,0,1100,350);
      ctx.fillStyle='black'; ctx.font='60px "Microsoft YaHei", sans-serif';
      ctx.fillText('学习笔记',55,110); ctx.fillText('StudyFlow',55,255);
      ctx.fillText('数学课堂',640,110); ctx.fillText('English',640,255);
      canvas.toBlob(blob => {
        const input=new DataTransfer(); input.items.add(new File([blob],'columns.png',{type:'image/png'}));
        document.querySelector('.ocr-original').dispatchEvent(new DragEvent('drop',{dataTransfer:input,bubbles:true}));
        window.ocrClipboard = input;
      });
    }`);
    await wait(`document.querySelector('.ocr-image-clip img')?.naturalWidth === 1100`, 'drop preview');
    await delay(200);
    const zoom = () => evalPage(`parseInt(document.querySelector('.ocr-zoom-value').textContent)`);
    const initialZoom = await zoom();
    await click('.ocr-image-toolbar button[title="放大"]');
    assert(await zoom() > initialZoom);
    await click('.ocr-image-toolbar button[title="向右旋转 90 度"]');
    await wait(`document.querySelector('.ocr-image-stage').style.transform.includes('rotate(90deg)')`, 'rotation');
    await click('.ocr-image-toolbar button[title="恢复原图"]');
    await select(3, 'CROP');
    await wait(`!!document.querySelector('.ocr-crop-actions') && document.querySelector('.ocr-start').disabled && document.querySelector('.ocr-queue .primary').disabled`, 'pending crop blocks submissions');
    await evalPage(`document.querySelector('.ocr-image-viewport').scrollIntoView({block:'center',behavior:'instant'})`);
    await delay(150);
    const rect = await evalPage(`document.querySelector('.ocr-image-stage').getBoundingClientRect().toJSON()`);
    for (const [type, x, y, buttons] of [['mousePressed', .02,.05,1],['mouseMoved',.50,.9,1],['mouseReleased',.50,.9,0]]) {
      await send('Input.dispatchMouseEvent',{type,x:rect.left+rect.width*x,y:rect.top+rect.height*y,button:'left',buttons,clickCount:1});
    }
    await click('.ocr-crop-actions .primary');
    await wait(`document.querySelector('.ocr-parameter-bar label:nth-of-type(3) select').value === 'CROP' && parseInt(document.querySelector('.ocr-image-stage').style.width) < 1100 && !document.querySelector('.ocr-start').disabled`, 'crop range');
    await click('.ocr-start');
    await wait(`${editor}?.value?.includes('StudyFlow')`, 'real recognition of left crop');
    const cropped = (await history()).items[0];
    assert(cropped.imageWidth > 500 && cropped.imageWidth < 550 && cropped.imageHeight < 350);
    assert.doesNotMatch((await result(cropped.id)).originalText,/English|数学课堂/);
    await api(`/ocr/tasks/${cropped.id}?deleteSource=true`,{token,method:'DELETE',status:204});
    console.log(`Browser: real crop ${cropped.imageWidth}x${cropped.imageHeight}, no right column`);
    await select(3, 'IMAGE');
    await wait(`document.querySelector('.ocr-image-stage').style.width === '1100px'`, 'whole image restored');
    await click('.ocr-split-toggle');
    const handle = await evalPage(`document.querySelector('.ocr-split-handle').getBoundingClientRect().toJSON()`);
    for (const [type,dx,buttons] of [['mousePressed',0,1],['mouseMoved',30,1],['mouseReleased',30,0]]) {
      await send('Input.dispatchMouseEvent',{type,x:handle.left+handle.width/2+dx,y:handle.top+handle.height/2,button:'left',buttons,clickCount:1});
    }
    await wait(`Number(document.querySelector('.ocr-split-handle')?.ariaValueNow) > 50`, 'pointer divider');
    await click('.ocr-split-toggle');
    await click('.ocr-split-toggle');
    await evalPage(`document.querySelector('.ocr-split-handle').dispatchEvent(new KeyboardEvent('keydown',{key:'ArrowRight'}))`);
    await wait(`document.querySelector('.ocr-split-handle')?.ariaValueNow === '51'`, 'keyboard divider');
    await click('.ocr-start');
    await wait(`${editor}?.value?.includes('English') || document.querySelector('.ocr-queue-status .failure')`, 'real local result');
    const local = (await history()).items.find(t => t.fileName === 'columns.png');
    assert(local, await evalPage(`document.querySelector('.ocr-queue-item')?.textContent`));
    assert.equal(local.status, 'COMPLETED', local.errorMessage);
    assert.equal(local.splitRatio, .51);
    const data = await result(local.id);
    assert.match(data.originalText.replace(/\s/g,''), /学习笔记StudyFlow数学课堂English/i);
    assert(data.blocks.length >= 4 && data.blocks.every(b => b.polygon.length === 4 && b.confidence > 0));
    assert(data.blocks.at(-1).polygon[0].x > 550);
    await wait(`document.querySelectorAll('.ocr-box-overlay polygon').length >= 4`, 'real boxes');
    const edited = data.originalText + '\n已校对';
    await evalPage(`{
      const area = ${editor}; area.value = ${JSON.stringify(edited)}; area.dispatchEvent(new Event('input',{bubbles:true}));
      // Capture the clipboard boundary without replacing the developer's system clipboard.
      Object.defineProperty(navigator, 'clipboard', {value:{writeText:async text => { window.ocrCopied = text; }}});
    }`);
    await click('.ocr-result button[aria-label="复制全部内容"]');
    assert.equal(await evalPage('window.ocrCopied'), edited);
    await click('.ocr-more summary');
    await byText('.ocr-more button','保存校对结果');
    await wait(`!document.querySelector('.ocr-unsaved')`, 'local result saved');
    assert.equal((await result(local.id)).originalText, data.originalText);
    assert.equal(await api(`/ocr/tasks/${local.id}/export?format=txt`, {token, text:true}), edited);
    await click('.ocr-more summary');
    await send('Browser.setDownloadBehavior', { behavior:'allow', downloadPath: work });
    await click('.ocr-result button[aria-label="导出结果"]');
    await evalPage(`{ const source = document.querySelector('.ocr-dialog[open] select'); source.value = 'structured'; source.dispatchEvent(new Event('change',{bubbles:true})); }`);
    await click('.ocr-dialog[open] .ocr-export-formats button:nth-child(3)');
    await click('.ocr-dialog[open] .ocr-modal-actions .primary');
    const download = await until(async () => (await readdir(work)).find(name => name.endsWith('.json')), 'local JSON download');
    const exported = JSON.parse(await readFile(join(work,download),'utf8'));
    assert.deepEqual(exported.content.blocks, data.blocks);
    assert.equal(exported.content.splitRatio, .51);
    const appearance = () => evalPage(`({
      font: parseFloat(getComputedStyle(${editor}).fontSize),
      surface: getComputedStyle(document.querySelector('.ocr-result')).backgroundColor,
      button: getComputedStyle(document.querySelector('.ocr-start')).backgroundColor
    })`);
    const before = await appearance();
    await evalPage(`{ const root = document.documentElement; root.dataset.theme = 'dark';
      root.style.setProperty('--ui-font-size','20px'); root.style.setProperty('--accent-choice','#126450'); }`);
    await delay(250);
    const after = await appearance();
    assert(after.font > before.font);
    assert.notEqual(after.surface, before.surface);
    assert.equal(after.button, 'rgb(18, 100, 80)');
    for (const font of [12,14,16,18,20]) for (const [width, resultTab] of [[1440], [900], [390], [390,true]]) {
      await evalPage(`{const root=document.documentElement;root.style.setProperty('--ui-font-size','${font}px'); root.dataset.compact='${font===16||font===20}'; root.dataset.theme='${resultTab||font===20?'dark':'light'}'}`);
      await send('Emulation.setDeviceMetricsOverride', { width, height: 900, mobile: false, deviceScaleFactor: 1 });
      if (width===390) await click(resultTab ? '.ocr-mobile-tabs button:last-child' : '.ocr-mobile-tabs button:first-child');
      await delay(150);
      assert(Math.abs((await appearance()).font - font*15/14) < .1);
      const overflow = await evalPage(`(() => {
        const root = document.querySelector('.ocr-workspace');
        if (root.scrollWidth <= root.clientWidth + 1) return null;
        const edge = root.getBoundingClientRect().right;
        return [...root.querySelectorAll('*')].filter(e => e.getBoundingClientRect().right > edge + 1 && !e.closest('.ocr-history-table-wrap,.ocr-image-stage'))
          .map(e => [e.parentElement.className, e.className, Math.round(e.getBoundingClientRect().right - edge)]).slice(0, 15);
      })()`);
      assert.equal(overflow, null, `overflow ${width}/${font}: ${JSON.stringify(overflow)}`);
    }
    const handwritten = await api('/ocr/tasks', { token, method:'POST', key:randomUUID(), data:{
      fileId:local.fileId, engineId:local.engineId, mode:'HANDWRITING', language:'zh-en', options:[],
      range:'IMAGE', consent:true, revision:(await caps()).engines.find(e => e.id === local.engineId).revision, splitRatio:.51
    } });
    await finish(handwritten.id, 'COMPLETED');
    assert.match((await result(handwritten.id)).originalText, /English/i);
    assert.equal((await api('/users/me/statistics', { token })).totalOcrRecords, 1);
    await api(`/ocr/tasks/${handwritten.id}`, { token, method:'DELETE', status:204 });
    await api(`/ocr/tasks/${local.id}/result`, { token: other, status: 404 });
    await evalPage(`document.dispatchEvent(new ClipboardEvent('paste',{clipboardData:window.ocrClipboard,bubbles:true}))`);
    await wait(`document.querySelectorAll('.ocr-queue-item').length === 2`, 'clipboard preview');
    await click('.ocr-queue-select');
    await click('.ocr-mobile-tabs button:last-child');
    await evalPage(`{ const area = ${editor}; const start = area.value.indexOf('StudyFlow'); area.focus(); area.setSelectionRange(start, start + 9); }`);
    await click('.ocr-task-draft');
    await wait(`document.querySelector('dialog.learn-dialog textarea')?.value === 'StudyFlow'`, 'selected text learning draft');
    assert.equal((await api('/learning/tasks', { token })).total, 0);
    await api(`/ocr/tasks/${local.id}?deleteSource=true`, { token, method:'DELETE', status:204 });
    assert.equal((await api('/users/me/statistics', { token })).totalOcrRecords, 0);
    const upload = (bytes, ext) => api(`/ocr/files?filename=sample.${ext}`,{token,method:'POST',bytes,key:randomUUID()});
    await api('/ocr/files?filename=broken.png',{token,method:'POST',bytes:png.subarray(0,20),key:randomUUID(),status:400});
    await api('/ocr/files?filename=large.png',{token,method:'POST',bytes:Buffer.alloc(maxFileSize+1),key:randomUUID(),status:413});
    const localEngine = (await caps()).engines.find(e=>e.type==='LOCAL');
    for (const [kind, lines, expected, ext='png'] of [
      ['Chinese',['学习笔记'],/学习笔记/,'jpeg'], ['English',['StudyFlow English'],/English/i,'webp'],
      ['Formula',['x + 1 = 42'],/42/], ['Table',['Unit','42'],/42/],
      ['Question',['1. What is 4 + 6?', 'A. 10    B. 12'],/What/i],
      ['Document',['Course Notes','StudyFlow 2026'],/2026/], ['Blank',[],null]
    ]) {
      const url = await evalPage(`(() => {
        const canvas = document.createElement('canvas'); canvas.width=900; canvas.height=310;
        const ctx=canvas.getContext('2d'); ctx.fillStyle='white'; ctx.fillRect(0,0,900,310);
        ctx.fillStyle='black'; ctx.font='60px "Microsoft YaHei", sans-serif';
        ${JSON.stringify(lines)}.forEach((line,i)=>ctx.fillText(line,60,110+130*i));
        if ('${kind}'==='Table') {
          ctx.lineWidth=3;ctx.strokeRect(20,20,790,260);ctx.strokeRect(20,20,380,130);
          ctx.strokeRect(400,150,410,130);ctx.fillText('Label',450,110);ctx.fillText('Value',450,240);
        }
        return canvas.toDataURL('image/${ext}');
      })()`);
      assert(url.startsWith(`data:image/${ext};base64,`));
      const file = await upload(Buffer.from(url.split(',')[1],'base64'),ext);
      const created = await api('/ocr/tasks',{token,method:'POST',key:randomUUID(),data:{fileId:file.id,engineId:localEngine.id,mode:'GENERAL',language:'zh-en',range:'IMAGE',consent:true,revision:localEngine.revision}});
      const done = await finish(created.id,expected?'COMPLETED':'FAILED');
      if (expected) {
        const out=await result(created.id);
        console.log(`Real GENERAL ${kind}: ${JSON.stringify(out.originalText)}`);
        assert.match(out.originalText.replace(/\s/g,''),expected);
        assert(!out.formulas && !out.tables);
      } else assert.equal(done.errorCode,'OCR_NO_TEXT');
    }
    console.log('Blank, damaged and oversize files rejected');
    ({token,user} = await account());
    const remoteProvider = await provider('ocr-fixture','Probe fixture');
    const remote = await model(remoteProvider.id,'fixture-probe','Remote probe fixture');
    const remoteEngine = async () => (await caps()).engines.find(e=>e.id===remote);
    for (const [status, code, reason, state] of [
      [400,'unsupported_image_input','OCR_IMAGE_UNSUPPORTED','UNSUPPORTED'],
      [400,'invalid_request','UPSTREAM_HTTP_400','TEST_FAILED'],
      [429,'insufficient_quota','INSUFFICIENT_QUOTA','TEST_FAILED'],
      [401,'invalid_key','UPSTREAM_HTTP_401','TEST_FAILED']
    ]) {
      probeFailure = {status,code};
      const submitted = await api(`/ocr/engines/${remote}/test`,{token,method:'POST',key:randomUUID(),data:{profile:'VISION',mode:'GENERAL',language:'auto',revision:(await remoteEngine()).revision,consent:true}});
      assert.equal((await finish(submitted.id,'FAILED')).errorCode,reason);
      assert.equal((await remoteEngine()).verification.GENERAL.auto,state);
    }
    probeFailure=undefined;
    await send('Emulation.setDeviceMetricsOverride', {width:1440,height:1000,mobile:false,deviceScaleFactor:1});
    await send('Page.addScriptToEvaluateOnNewDocument', { source: `if (location.origin === ${JSON.stringify(origin)}) {
      localStorage.setItem('token', ${JSON.stringify(token)}); sessionStorage.setItem('studyflow.user.id', ${JSON.stringify(String(user.id))});
    }` });
    await send('Page.navigate', {url:`${origin}/ocr`});
    await select(2, remote);
    await select(1, 'en');
    await click('.ocr-advanced-toggle');
    await click('.ocr-advanced-options input[value=orientation]');
    probeReply=Promise.resolve('mismatch');
    await click('.ocr-probe');
    await wait(`document.querySelector('.ocr-mode-tabs em')?.textContent === '检测失败'`, 'failed probe on workbench');
    assert(dialogs.at(-1).includes('服务器生成的测试图'));
    assert.equal((await remoteEngine()).verification.GENERAL.en,'TEST_FAILED');
    assert.equal((await history()).total,0);
    probeReply=null;
    const page = await send('DOM.getDocument');
    const fileInput = await send('DOM.querySelector', {nodeId:page.root.nodeId,selector:'input[type=file][multiple]'});
    await send('DOM.setFileInputFiles',{nodeId:fileInput.nodeId,files:[image]});
    probeFailure={status:401,code:'invalid_key'};
    await click('.ocr-start');
    await wait(`!!document.querySelector('.ocr-queue-status .failure') && document.querySelector('.ocr-start')?.textContent.includes('重试')`, 'failed recognition retry button');
    probeFailure=undefined;
    reply='SF 64291';
    await click('.ocr-start');
    await wait(`!!document.querySelector('.ocr-queue-status [role=progressbar],.ocr-queue-status progress')`, 'running task indicator');
    await wait(`${editor}?.value === 'SF 64291'`, 'retry result');
    assert.match(requests.at(-1).prompt,/Expected script: English/);
    assert.match(requests.at(-1).prompt,/Read rotated text/);
    assert.equal((await history()).total,2);
    console.log('Browser: remote probe consent, failure, advanced prompt, progress and 401 retry');
    console.log('RapidOCR: real Chinese + English, left-to-right columns, boxes, confidence, ownership, deletion, responsive widths');
  }
  assert.ifError(fixtureError);
  console.log('HTTP: history edit/search/export, account isolation, mode restrictions, explicit route switch, 401/retry, timeout and cancellation');
} catch (error) {
  for (const child of children) if (child.output) console.error(child.output);
  const logDir = join(work, 'logs');
  for (const file of await readdir(logDir).catch(() => [])) if (file.endsWith('.log')) {
    const lines = (await readFile(join(logDir, file), 'utf8')).split('\n');
    const trace = error.message.match(/[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}/)?.[0];
    const diagnostics = lines.filter(line => (trace && line.includes(trace)) || line.includes('event=document_failed'));
    if (diagnostics.length) console.error(diagnostics.slice(-10).join('\n'));
  }
  throw fixtureError || error;
} finally {
  socket?.close();
  fixture.closeAllConnections(); fixture.close();
  for (const child of children.reverse()) child.kill();
  // Chrome subprocesses may briefly retain files after the browser exits.
  if (dirname(await realpath(work)) === tempRoot)
    await rm(work, { recursive: true, force: true, maxRetries: 6, retryDelay: 250 }).catch(() => {});
}
