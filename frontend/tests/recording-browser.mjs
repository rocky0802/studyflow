// Run through AiChatIntegrationTest#recordingBrowser, never against a configured user database.
import { spawn } from 'node:child_process';
import { mkdtemp, readFile, readdir, rm, stat } from 'node:fs/promises';
import { get } from 'node:http';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { setTimeout as sleep } from 'node:timers/promises';
import assert from 'node:assert/strict';
import { createServer } from 'vite';

const token = process.env.RECORDING_TEST_TOKEN;
delete process.env.RECORDING_TEST_TOKEN;
assert(token && /^http:\/\/127\.0\.0\.1:\d+$/.test(process.env.VITE_BACKEND_URL));
process.env.VITE_API_BASE_URL = '/api';
// Keep this isolated proxy same-origin even when another Vite instance owns port 5173.
const server = await createServer({ server: { host: '127.0.0.1', port: 0, open: false, proxy: {
  '/api': { target: process.env.VITE_BACKEND_URL, changeOrigin: true, configure(proxy) {
    proxy.on('proxyReq', (out, req) => {
      if (req.headers.origin === `http://127.0.0.1:${server.httpServer.address().port}`) {
        out.setHeader('Origin', process.env.VITE_BACKEND_URL);
      }
    });
  } }
} }, logLevel: 'error' });
const dir = await mkdtemp(join(tmpdir(), 'studyflow-recording-'));
let chrome, socket;
async function until(test, label) {
  for (let i = 0; i < 100; i++) {
    const result = await test();
    if (result) return result;
    await sleep(125);
  }
  throw new Error(`Timeout: ${label}`);
}
try {
  await server.listen();
  const origin = `http://127.0.0.1:${server.httpServer.address().port}`;
  chrome = spawn(process.env.CHROME_BIN || 'C:/Program Files/Google/Chrome/Application/chrome.exe', [
    '--headless=new', '--no-first-run', '--disable-background-networking', '--use-fake-device-for-media-stream',
    '--remote-debugging-port=0', `--user-data-dir=${dir}`, 'about:blank'
  ], { windowsHide: true, stdio: 'ignore' });
  const port = await until(() => readFile(join(dir, 'DevToolsActivePort'), 'utf8').then(s => Number(s.split('\n')[0])).catch(() => 0), 'Chrome');
  const targets = await new Promise((resolve, reject) => {
    get({ hostname: '127.0.0.1', port, path: '/json/list' }, async res => {
      try { let json = ''; for await (const chunk of res) json += chunk; resolve(JSON.parse(json)); }
      catch (error) { reject(error); }
    }).on('error', reject);
  });
  socket = new WebSocket(targets.find(t => t.type === 'page').webSocketDebuggerUrl);
  await new Promise((resolve, reject) => { socket.onopen = resolve; socket.onerror = reject; });
  let counter = 0;
  const pending = new Map();
  function send(method, params = {}) {
    const id = ++counter;
    return new Promise((resolve, reject) => {
      pending.set(id, msg => msg.error ? reject(new Error(msg.error.message)) : resolve(msg.result));
      socket.send(JSON.stringify({ id, method, params }));
    });
  }
  socket.onmessage = ({ data }) => {
    const msg = JSON.parse(data);
    if (msg.method === 'Page.javascriptDialogOpening') void send('Page.handleJavaScriptDialog', { accept: true });
    pending.get(msg.id)?.(msg);
    pending.delete(msg.id);
  };
  async function evaluate(expression) {
    const response = await send('Runtime.evaluate', { expression, returnByValue: true, awaitPromise: true, userGesture: true });
    if (response.exceptionDetails) throw new Error(response.exceptionDetails.text);
    return response.result.value;
  }
  const wait = expression => until(() => evaluate(expression), expression);
  const click = text => wait(`(() => {
    const b = [...document.querySelectorAll('button:not(:disabled)')].find(b => b.textContent.trim() === '${text}' && b.offsetWidth);
    if (b) { b.focus(); b.click(); return true; }
  })()`);
  await send('Page.enable');
  await send('Network.enable');
  const offline = value => send('Network.emulateNetworkConditions', { offline: value, latency: 0, downloadThroughput: -1, uploadThroughput: -1 });
  const microphone = allow => send('Browser.grantPermissions', { origin, permissions: allow ? ['audioCapture'] : [] });
  await microphone(false);
  await send('Browser.setDownloadBehavior', { behavior: 'allow', downloadPath: dir });
  await send('Page.addScriptToEvaluateOnNewDocument', { source: `if(location.origin === ${JSON.stringify(origin)}) {
    localStorage.setItem('token',${JSON.stringify(token)});sessionStorage.setItem('studyflow.user.id','1');
  }` });
  await send('Page.navigate', { url: `${origin}/recording` });
  async function begin(title) {
    await click('新建录音');
    await wait(`!!document.querySelector('[role=dialog] .button-primary')`);
    if (title) await evaluate(`{const field=document.querySelector('.recording-modal input'); field.value=${JSON.stringify(title)}; field.dispatchEvent(new Event('input',{bubbles:true}));}`);
    await evaluate(`document.querySelector('[role=dialog] .button-primary').click()`);
  }
  try {
    await click('新建录音');
    await wait(`document.querySelector('.recording-modal')?.contains(document.activeElement)`);
    await send('Input.dispatchKeyEvent', { type: 'keyDown', key: 'Escape', code: 'Escape', windowsVirtualKeyCode: 27 });
    await send('Input.dispatchKeyEvent', { type: 'keyUp', key: 'Escape', code: 'Escape', windowsVirtualKeyCode: 27 });
    await wait(`!document.querySelector('.recording-modal') && !document.documentElement.classList.contains('has-overlay') && document.activeElement?.textContent.trim() === '新建录音'`);
    await click('新建录音');
    await evaluate(`document.querySelector('.recording-modal h3').click()`);
    assert(await evaluate(`!!document.querySelector('.recording-modal')`));
    await send('Input.dispatchMouseEvent', { type: 'mousePressed', x: 2, y: 2, button: 'left', clickCount: 1 });
    await send('Input.dispatchMouseEvent', { type: 'mouseReleased', x: 2, y: 2, button: 'left', clickCount: 1 });
    await wait(`!document.querySelector('.recording-modal')`);
    await begin();
    await wait(`document.body.innerText.includes('麦克风权限被拒绝')`);
    assert.equal(await evaluate(`document.querySelectorAll('.history-row').length`), 0);
    await microphone(true);
    await evaluate(`window.originalMic = navigator.mediaDevices.getUserMedia.bind(navigator.mediaDevices); navigator.mediaDevices.getUserMedia = () => Promise.reject(new DOMException('Could not start audio source', 'NotReadableError'))`);
    await begin();
    await wait(`document.body.innerText.includes('麦克风无法读取')`);
    await evaluate(`navigator.mediaDevices.getUserMedia = window.originalMic`);
    await begin('StudyFlow recovery');
    await wait(`!!document.querySelector('.live-label.recording')`);
    await sleep(1200);
    await click('标记重点');
    await click('暂停');
    await click('继续');
    await sleep(600);
    await evaluate(`window.originalSetItem = Storage.prototype.setItem; Storage.prototype.setItem = function (key, value) {
      if (key.startsWith('studyflow.recordings.v1:')) throw new DOMException('Quota exceeded', 'QuotaExceededError');
      return window.originalSetItem.call(this, key, value);
    }`);
    await click('结束录音');
    await wait(`document.body.innerText.includes('本机保存失败')`);
    assert.equal(await evaluate(`document.querySelectorAll('.history-row').length`), 0);
    assert.equal(await evaluate(`document.querySelector('.recording-stats strong').textContent.trim()`), '0');
    assert.equal(await evaluate(`JSON.parse(localStorage.getItem('studyflow.recordings.v1:1') || '[]').length`), 0);
    await click('下载音频');
    const emergency = await until(async () => (await readdir(dir)).find(f => f === 'StudyFlow recovery.webm'), 'Emergency audio download');
    assert((await stat(join(dir, emergency))).size > 1000);
    await evaluate(`Storage.prototype.setItem = window.originalSetItem`);
    await click('重试保存');
    await wait(`!document.querySelector('.recovery-panel') && JSON.parse(localStorage.getItem('studyflow.recordings.v1:1') || '[]').length === 1`);
    if (await evaluate(`!!document.querySelector('.back-to-recordings')`)) {
      await evaluate(`document.querySelector('.back-to-recordings').click()`);
    }
    await wait(`document.querySelectorAll('.history-row').length === 1`);
    await begin('StudyFlow server');
    await wait(`!!document.querySelector('.live-label.recording')`);
    await sleep(800);
    await evaluate(`window.originalTransaction = IDBDatabase.prototype.transaction; IDBDatabase.prototype.transaction = function (stores, mode, ...args) {
      const tx = window.originalTransaction.call(this, stores, mode, ...args);
      if (mode === 'readwrite' && Array.isArray(stores) && stores.includes('audio')) {
        const put = IDBObjectStore.prototype.put;
        const store = tx.objectStore('audio');
        const request = put.call(store, { id: 'aborted-fixture', blob: new Blob(['test']) });
        request.addEventListener('success', () => tx.abort());
      }
      return tx;
    }`);
    await click('结束录音');
    await wait(`document.querySelector('.recovery-panel')?.textContent.includes('本机保存失败')`);
    assert.equal(await evaluate(`document.querySelectorAll('.history-row').length`), 1);
    assert.equal(await evaluate(`document.querySelector('.recording-stats strong').textContent.trim()`), '1');
    await evaluate(`IDBDatabase.prototype.transaction = window.originalTransaction`);
    await click('重试保存');
    await wait(`location.pathname.startsWith('/recording/') || document.querySelectorAll('.history-row').length === 2`);
    await evaluate(`document.querySelector('.history-title button')?.click()`);
    await wait(`location.pathname.startsWith('/recording/') && !!document.querySelector('.transcription')`);
    await offline(true);
    await click('同步到 StudyFlow 服务器');
    await wait(`document.querySelector('.copy-status')?.textContent.includes('同步失败')`);
    await offline(false);
    await click('重试同步');
    await wait(`document.querySelector('.copy-status')?.textContent.includes('已同步')`);
    const transcript = '## 浏览器手动编辑测试\n\n| A | B |\n| - | - |\n| 1 | 2 |\n\n$x^2$';
    const editor = `document.querySelector('textarea[aria-label="转写文本"]')`;
    await click('编辑');
    await wait(`${editor} && !${editor}.disabled`);
    await evaluate(`{const t=${editor}; t.value=${JSON.stringify(transcript)}; t.dispatchEvent(new Event('input',{bubbles:true}));}`);
    await click('保存课堂转写');
    const rendered = `document.querySelector('.recording-reading h2')?.textContent === '浏览器手动编辑测试' && !!document.querySelector('.recording-reading table') && !!document.querySelector('.recording-reading .katex')`;
    await wait(rendered);
    await click('保存为学习笔记');
    await wait(`document.body.innerText.includes('查看已保存的笔记')`);
    await click('知识点');
    await click('编辑');
    await evaluate(`{const t=document.querySelector('textarea[aria-label="知识点"]'); t.value=${JSON.stringify(transcript)}; t.dispatchEvent(new Event('input',{bubbles:true}));}`);
    await click('保存知识点');
    await wait(rendered);
    assert(await evaluate(`(() => {
      const width = selector => document.querySelector(selector).getBoundingClientRect().width;
      return width('.recording-reading') >= width('.transcription') - 1 && width('.recording-reading') >= .9 * width('.detail-content');
    })()`));
    await click('删除本机副本');
    await wait(`document.querySelector('.copy-status')?.textContent.includes('本机：无副本')`);
    await send('Page.reload');
    await sleep(500);
    await wait(`document.readyState === 'complete' && ${rendered}`);
    await wait(`!!document.querySelector('audio')?.src`);
    await evaluate(`document.querySelector('.player-play').click()`);
    await wait(`document.querySelector('audio')?.currentTime > 0`);
    await click('下载音频');
    const file = await until(async () => (await readdir(dir)).find(f => f === 'StudyFlow server.webm'), 'Server audio download');
    const bytes = (await stat(join(dir, file))).size;
    assert(bytes > 1000);
    await send('Emulation.setDeviceMetricsOverride', { width: 390, height: 844, deviceScaleFactor: 1, mobile: true });
    await sleep(300);
    assert(await evaluate(`document.documentElement.scrollWidth <= innerWidth`));
    await click('删除服务器副本');
    await wait(`location.pathname === '/recording'`);
    console.log(`Recording browser OK: ${bytes} WebM bytes; overlay, permission errors, quota and transaction recovery, repeated recordings, offline retry, full-width Markdown, note, scoped deletion, cloud reload, playback and mobile`);
    await send('Emulation.setDeviceMetricsOverride', { width: 1440, height: 960, deviceScaleFactor: 1, mobile: false });
    await send('Page.navigate', { url: `${origin}/knowledge` });
    const fill = (selector, value) => wait(`(() => {
      const field = document.querySelector(${JSON.stringify(selector)});
      if (!field || field.disabled) return false;
      field.value = ${JSON.stringify(value)};
      field.dispatchEvent(new Event(field.tagName === 'SELECT' ? 'change' : 'input', {bubbles:true}));
      return true;
    })()`);
    await click('新建知识库');
    await fill('.knowledge-dialog input[required]', '实验课程');
    await evaluate(`document.querySelector('.knowledge-dialog details').open=true`);
    await fill('.knowledge-dialog select:has(option[value="KEYWORD"])', 'KEYWORD');
    await click('创建知识库');
    await wait(`!!document.querySelector('.knowledge-base-card')`);
    await evaluate(`document.querySelector('.knowledge-base-card').click()`);
    await fill('.kb-import [aria-label="导入方式"]', 'TEXT');
    await fill('.kb-import textarea', '# 光谱\n光谱仪预热 47 秒。');
    await click('确认导入');
    const preview = `document.querySelector('.kb-preview article')?.textContent.includes('47 秒')`;
    await wait(preview);
    await send('Page.reload');
    await wait(`document.readyState==='complete' && performance.getEntriesByType('navigation')[0]?.type==='reload' && ${preview}`);
    await click('检索测试');
    await fill('.kb-assistant textarea', '光谱仪');
    await click('运行检索');
    await wait(`document.querySelector('.kb-sources')?.textContent.includes('47 秒')`);
    await send('Emulation.setDeviceMetricsOverride', { width: 390, height: 844, deviceScaleFactor: 1, mobile: true });
    await click('知识助手');
    await wait(`!!document.querySelector('.kb-sources a')?.getClientRects().length`);
    await evaluate(`document.querySelector('.kb-sources a').click()`);
    await wait(`!!document.querySelector('.kb-preview .highlight')?.getClientRects().length && document.querySelector('.kb-preview .highlight').textContent.includes('47 秒')`);
    console.log('Knowledge browser OK: create, import, parse, reload, keyword search and citation highlight');
  } catch (error) {
    console.error(await evaluate(`document.body.innerText.slice(-650)`));
    throw error;
  }
} finally {
  socket?.close();
  if (chrome?.pid && chrome.exitCode === null) {
    const closed = new Promise(resolve => chrome.once('exit', resolve));
    chrome.kill();
    await closed;
  }
  await server.close();
  await rm(dir, { recursive: true, force: true, maxRetries: 5 });
}
