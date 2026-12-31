import assert from 'node:assert/strict';
import { spawn } from 'node:child_process';
import { mkdtemp, readFile } from 'node:fs/promises';
import { get } from 'node:http';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { setTimeout as delay } from 'node:timers/promises';
import { createServer } from 'vite';

const now = '2026-01-01T12:00:00Z';
const sample = '# Heading\n\nParagraph with $x^2$.\n\n| A | B |\n| - | - |\n| 1 | 2 |\n\n```js\nconst x = 1;\n```';
const page = (...items) => ({ items, total: items.length, page: 1, pageSize: 30 });
const note = { id: 'sample', title: 'Typography note', summary: 'Note summary', tags: [], sourceType: 'MANUAL', version: 1, content: sample, createdAt: now, updatedAt: now };
const base = { id: 'sample', name: 'Typography library', tags: ['Sample'], description: 'Sample description', category: '其他', strategy: 'KEYWORD', documentCount: 1, readyDocumentCount: 1, totalSize: 10, createdAt: now, updatedAt: now };
const doc = { id: 'doc', knowledgeBaseId: 'sample', name: 'sample.md', sourceType: 'UPLOAD', fileType: 'md', size: 10, parsed: true, status: 'READY', chunkCount: 1, createdAt: now, updatedAt: now };
const chat = { id: 'sample', title: 'Typography chat', createdAt: now, updatedAt: now };
let overview = { planned: 0, completed: 0 }, overviewFailure = false, pauseOverview, overviewRequests = 0;
const fixtures = {
  '/users/me': { id: '1', username: 'Typography', email: 'sample@example.test', bio: '', createdAt: now },
  '/users/me/statistics': { totalStudyMinutes: 1234562, todayStudySeconds: 3720, totalConversations: 20, totalNotes: 8, completedTasks: 16, totalOcrRecords: 4 },
  '/notes': page(note), '/notes/sample': note,
  '/knowledge-bases': page(base), '/knowledge-bases/sample': base,
  '/knowledge-bases/statistics': { totalKnowledgeBases: 1, totalDocuments: 1, parsedDocuments: 1, readyDocuments: 1, totalStorageBytes: 10 },
  '/knowledge-bases/sample/documents': page(doc), '/knowledge-documents/doc': doc,
  '/knowledge-documents/doc/chunks': page({ id: 'chunk', chunkIndex: 0, section: '# Heading', content: `${sample}\n\n**结论：看不到。**\n\n1. **复制粘贴正文**` }),
  '/tasks': page({ id: 'sample', name: 'Typography task', description: 'Task description', type: 'reminder', enabled: true, scheduleType: 'daily', runTime: '09:00', notificationChannels: [], createdAt: now, updatedAt: now }),
  '/tasks/statistics': { total: 1, enabled: 1, todayPending: 1, failed: 0 },
  '/settings/learning': { timezone: 'Pacific/Honolulu', reviewTime: '19:00' },
  '/notification-preferences': { inApp:true, quiet:false, start:'22:00', end:'08:00', timezone:'Asia/Shanghai', events:{}, labels:{} },
  '/chat/attachments/limits': { image:2048, document:2048, audio:2048, count:4, extensions:['txt','md','png'] },
  '/chat/conversations': page(chat), '/chat/conversations/sample': chat,
  '/chat/conversations/sample/messages': page({ id: 'a', role: 'user', content: 'Test prompt', status: 'completed' }, { id: 'b', role: 'assistant', content: sample, status: 'completed' }),
  '/workspace/daily-suggestion': { title: '学习建议', content: '复习笔记', status: 'DISABLED' },
  '/learning/tasks/statistics': { date: '2026-01-01', timezone: 'Asia/Shanghai', todayTotal: 0, todayCompleted: 0, todayPending: 0, todayInProgress: 0, todayCompletionRate: 0, totalCompleted: 16, todayStudyMinutes: 15, dailyTargetMinutes: 60 },
  '/learning/tasks/today': page(), '/learning/tasks': page(),
  '/learning/tasks/calendar': { '2026-01-01': 2 }, '/learning/plans': page(), '/learning/plans/generations': [],
};

process.env.VITE_API_BASE_URL = '/api';
process.env.VITE_NOTES_MOCK = 'false';
process.env.VITE_TASKS_MODE = 'api';
const livePort = process.env.STUDYFLOW_TEST_LEARNING_PORT;
const liveToken = process.env.STUDYFLOW_TEST_LEARNING_TOKEN;
if (livePort || liveToken) assert(/^\d{1,5}$/.test(livePort ?? '') && liveToken, 'Expected isolated backend port and token');
const server = await createServer({ server: { host: '127.0.0.1', port: 0,
  ...(livePort ? { proxy: { '/api': { target: `http://127.0.0.1:${livePort}` } } } : {}) }, plugins: [{
  name: 'typography-fixtures',
  configureServer(vite) {
    if (livePort) return;
    vite.middlewares.use('/api', async (req, res) => {
      const path = new URL(req.url, 'http://localhost').pathname;
      res.setHeader('Content-Type', 'application/json');
      if (path === '/tasks/schedule/preview') return res.end(JSON.stringify({ data: ['2026-12-31T22:01:00Z'] }));
      if (req.method === 'POST' && path.startsWith('/workspace/sessions')) {
        res.end(JSON.stringify({ data: { id: 'fixture', sequence: 1, endedAt: null } }));
        return;
      }
      if (req.method !== 'GET') { res.writeHead(204).end(); return; }
      if (path === '/workspace/overview') {
        overviewRequests++;
        if (pauseOverview) await pauseOverview;
        if (overviewFailure) { res.writeHead(503).end(JSON.stringify({ message: 'Unavailable' })); return; }
        const { planned, completed } = overview;
        res.end(JSON.stringify({ data: {
          welcome: { date: '2026-01-01', weekday: '星期四', timezone: 'Asia/Shanghai', greeting: '你好' },
          progress: { planned, completed, pending: planned - completed, percent: 99, targetMinutes: 60, studySeconds: 900 },
          statistics: { documents: { total: 0, parsed: 0, indexed: 0, pending: 0, failed: 0 }, weekSeconds: 900, todaySeconds: 900, monthSeconds: 900, totalSeconds: 900, weekPlanned: planned, weekCompleted: completed + 1, weekScheduledCompleted: completed, weekCompletionPercent: planned ? Math.round(100 * completed / planned) : null, totalCompleted: completed + 1, streak: 1, longestStreak: 1 },
          todos: [], activities: [], trend: { days: [], totalSeconds: 900 },
        } }));
        return;
      }
      res.end(JSON.stringify({ data: fixtures[path] ?? [] }));
    });
  }
}] });
let chrome, socket;
async function until(fn, label) {
  const end = Date.now() + 20_000;
  do { const result = await fn(); if (result) return result; await delay(100); } while (Date.now() < end);
  throw new Error(`Timed out: ${label}`);
}
try {
  await server.listen();
  const origin = `http://127.0.0.1:${server.httpServer.address().port}`;
  const profile = await mkdtemp(join(tmpdir(), 'studyflow-type-'));
  chrome = spawn(process.env.CHROME_BIN || 'C:/Program Files/Google/Chrome/Application/chrome.exe', [
    '--headless=new', '--no-first-run', '--disable-background-networking', '--remote-debugging-port=0', `--user-data-dir=${profile}`, 'about:blank'
  ], { windowsHide: true, stdio: 'ignore' });
  chrome.on('error', console.error);
  const port = await until(() => readFile(join(profile, 'DevToolsActivePort'), 'utf8').then(s => +s.split('\n')[0]).catch(() => 0), 'Chrome');
  const targets = await new Promise((resolve, reject) => {
    get({ hostname: '127.0.0.1', port, path: '/json/list' }, async res => {
      try { let json = ''; for await (const chunk of res) json += chunk; resolve(JSON.parse(json)); }
      catch (error) { reject(error); }
    }).on('error', reject);
  });
  socket = new WebSocket(targets.find(t => t.type === 'page').webSocketDebuggerUrl);
  await new Promise((resolve, reject) => { socket.onopen = resolve; socket.onerror = reject; });
  let sequence = 0;
  const pending = new Map();
  const diagnostics = { exceptions: 0, consoleErrors: 0, httpErrors: {} };
  socket.onmessage = ({ data }) => {
    const { id, result, error, method, params } = JSON.parse(data);
    if (method === 'Runtime.exceptionThrown') {
      diagnostics.exceptions++;
      if (!livePort) console.log('Fixture exception:', params.exceptionDetails.exception?.description?.split('\n').slice(0,2).join(' '));
    }
    if (method === 'Runtime.consoleAPICalled' && params.type === 'error') {
      diagnostics.consoleErrors++;
      if (!livePort) console.log('Fixture console:', params.args.map(a => a.description ?? a.value).join(' ').slice(0,180));
    }
    if (method === 'Network.responseReceived' && params.response.status >= 400) {
      const code = `${params.response.status} ${new URL(params.response.url).pathname.replace(/[0-9a-f-]{8,}/gi, ':id')}`;
      diagnostics.httpErrors[code] = (diagnostics.httpErrors[code] ?? 0) + 1;
    }
    if (!pending.has(id)) return;
    const [resolve, reject] = pending.get(id);
    pending.delete(id);
    if (error) reject(new Error(error.message)); else resolve(result);
  };
  const send = (method, params = {}) => new Promise((resolve, reject) => {
    const id = ++sequence;
    pending.set(id, [resolve, reject]);
    socket.send(JSON.stringify({ id, method, params }));
  });
  async function evaluate(expression) {
    const { result, exceptionDetails } = await send('Runtime.evaluate', { expression, returnByValue: true, awaitPromise: true });
    if (exceptionDetails) throw new Error(result.description || exceptionDetails.text);
    return result.value;
  }
  const js = JSON.stringify;
  const has = selector => evaluate(`!!document.querySelector(${js(selector)})`);
  const click = selector => evaluate(`document.querySelector(${js(selector)}).click()`);
  const font = selector => evaluate(`parseFloat(getComputedStyle(document.querySelector(${js(selector)})).fontSize)`);
  const set = (selector, value, event) => evaluate(`(() => {const el=document.querySelector(${js(selector)});el.value=${js(value)};el.dispatchEvent(new Event(${js(event)}, {bubbles:true}));})()`);
  const sizeControl = 'input[aria-label="界面字体大小"]';
  const chatControl = 'select[aria-label="聊天内容字号"]';
  const ui = size => set(sizeControl, size, 'input');
  const viewport = (width, mobile = false, height = 900) => send('Emulation.setDeviceMetricsOverride', { width, height, mobile, deviceScaleFactor: 1 });
  const switchAt = index => `.settings-item:has([role="switch"]):nth-last-child(${index}) [role="switch"]`;
  const near = (actual, expected) => assert.ok(Math.abs(actual - expected) <= .02, `${actual} != ${expected}`);
  async function waitForPage(path, selector) {
    try {
      await until(() => evaluate(`location.pathname + location.search === ${js(path)} && document.readyState !== 'loading' && !!document.querySelector(${js(selector)})`), `${path}: ${selector}`);
    } catch (error) {
      const state = await evaluate(`({ path: location.pathname, ready: document.readyState, alert: document.querySelector('main [role=alert]')?.textContent.trim() })`);
      throw new Error(`${error.message}; page state: ${JSON.stringify(state)}`, { cause: error });
    }
  }
  async function open(path, selector) {
    const result = await send('Page.navigate', { url: origin + path });
    assert(!result.errorText, `Navigation to ${path} failed: ${result.errorText}`);
    await waitForPage(path, selector);
  }
  async function nav(path, selector) {
    await click(`.nav-item[href="${path}"]`);
    await until(() => has(selector), selector);
  }
  await send('Runtime.enable');
  await send('Network.enable');
  await viewport(1440);
  if (liveToken) {
    await send('Page.navigate', { url: origin + '/profile' });
    await waitForPage('/login', '#user-email');
    await open('/register', '#register-username');
    const testMail = 'browser-check@example.test';
    const testPassword = 'Check9-' + crypto.randomUUID();
    for (const [field,value] of Object.entries({username:'BrowserCheck',email:testMail,password:testPassword,confirm:testPassword})) {
      await set('#register-' + field, value, 'input');
    }
    await click('.login-submit');
    await until(() => has('.form-message-success'), 'isolated registration');
    await open('/login', '#user-email');
    await set('#user-email', testMail, 'input');
    await set('#password', testPassword, 'input');
    await click('.remember-me input');
    await click('.login-submit');
    await until(() => has('.logout-button'), 'signed in');
    await open('/profile', '.pf-stat-link');
    await click('.logout-button');
    await until(() => evaluate(`location.pathname === '/login' && !localStorage.getItem('token')`), 'logout');
    await open('/login', '.login-input input');
    assert(await evaluate(`document.querySelector('#user-email').value === ${js(testMail)} && !document.querySelector('#password').value`));
    console.log('Auth browser OK: guard, registration, login, refresh, logout and remembered email only');
    await evaluate(`localStorage.setItem('token',${js(liveToken)})`);
    const textIs = (selector, text) => evaluate(`document.querySelector(${js(selector)})?.textContent.trim() === ${js(text)}`);
    const ring = '.progress-ring span';
    await open('/dashboard', ring);
    await until(() => textIs(ring, '0'), 'empty dashboard');
    await nav('/learning', '.learn-hero .learn-primary:not(:disabled)');
    for (let i = 1; i <= 5; i++) {
      await click('.learn-hero .learn-primary');
      await until(() => has('.learn-dialog[open] input[required]'), 'new task');
      await set('.learn-dialog input[required]', `Browser study ${i}`, 'input');
      await click('.learn-dialog button.learn-primary');
      await until(() => textIs('.learn-metrics article:first-child strong', String(i)), `task ${i} persisted`);
    }
    await open('/dashboard', ring);
    await until(() => textIs(ring, '0/5'), 'dashboard has five tasks');
    await open('/learning', '.learn-card h3');
    await send('Emulation.setFocusEmulationEnabled', { enabled: true });
    assert(await evaluate(`document.hasFocus() && !document.hidden`), 'Learning timer requires a foreground page');
    const taskAction = label => until(() => evaluate(`(() => {
        const button = [...document.querySelectorAll('.learn-card button')].find(b => b.textContent.trim() === ${js(label)} && !b.disabled);
        if (!button) return false;
        button.click();
        return true;
      })()`), `task action: ${label}`);
    const timerLabel = '.learn-card [role="status"]';
    await taskAction('开始学习');
    try {
      await until(() => textIs(timerLabel, '有效学习计时中'), 'task timer started');
    } catch (error) {
      const state = await evaluate(`({
        focused: document.hasFocus(), hidden: document.hidden,
        actions: [...document.querySelectorAll('.learn-card [data-learning-control]')].map(el => el.textContent.trim()),
        alert: document.querySelector('.learn-page [role=alert]')?.textContent,
        requests: performance.getEntriesByType('resource').filter(e => /\\/sessions|\\/start$/.test(e.name)).map(e => [e.name, e.responseStatus])
      })`);
      throw new Error(error.message + ': ' + JSON.stringify(state), { cause: error });
    }
    await nav('/dashboard', ring);
    await until(() => evaluate(`performance.getEntriesByType('resource').some(entry =>
      entry.name.includes('/workspace/sessions/') && entry.name.endsWith('/heartbeat') && entry.responseStatus === 200)`),
      'task heartbeat received on dashboard');
    await nav('/learning', '.learn-card h3');
    await until(() => textIs(timerLabel, '有效学习计时中'), 'task timer survived navigation');
    await taskAction('暂停');
    await until(() => evaluate(`document.querySelectorAll('.learn-card').length === 5 && !document.querySelector(${js(timerLabel)})`), 'task paused');
    for (let i = 1; i <= 2; i++) {
      await taskAction('完成');
      await until(() => textIs('.learn-metrics article:nth-child(2) strong', String(i)), `${i} completion recorded`);
    }
    await open('/dashboard', ring);
    await until(() => textIs(ring, '2/5'), 'dashboard completions');
    assert(await evaluate(`document.querySelector('.focus-progress').textContent.includes('40%')`));
    await open('/profile', '.pf-stat-link strong');
    await until(() => textIs('.pf-stat-link strong', '2'), 'profile completions');
    await click('.pf-stat-link');
    await until(() => evaluate(`document.querySelector('.learn-filters select')?.value === 'COMPLETED' && document.querySelectorAll('.learn-card').length === 2`), 'completed tasks view');
    await click('.learn-hero .learn-button:not(.learn-primary)');
    await until(() => has('.learn-dialog[open] textarea[required]'), 'AI form');
    await set('.learn-dialog textarea[required]', 'Review Java interfaces', 'input');
    await set('.learn-dialog input[type="number"][max="600"]', '180', 'input');
    await click('.learn-dialog button.learn-primary');
    await until(() => has('.learn-draft-task summary'), 'real API returns AI draft');
    assert.equal(await evaluate(`fetch('/api/learning/tasks', {headers: {Authorization: 'Bearer ' + localStorage.getItem('token')}}).then(r => r.json()).then(x => x.data.total)`), 5);
    await click('.learn-draft-task summary');
    await set('.learn-draft-task input[required]', 'Browser revised AI task', 'input');
    await click('.learn-draft button.learn-primary');
    await until(() => textIs('.learn-card h3', 'Browser revised AI task'), 'confirmed task persisted');
    await nav('/dashboard', ring);
    await until(() => textIs(ring, '2/6'), 'dashboard includes confirmed task');
    await evaluate(`window.__studyflowBeforeReload = true`);
    await send('Page.reload');
    await until(() => evaluate(`!window.__studyflowBeforeReload`), 'dashboard document reloaded');
    await waitForPage('/dashboard', ring);
    await until(() => textIs(ring, '2/6'), 'dashboard includes confirmed task after reload');
    console.log('Learning end-to-end OK: browser -> Spring Boot -> H2 and local model fixture');
    await click('.user-card[href="/profile"]');
    await waitForPage('/profile', '.pf-stat-link strong');
    await nav('/settings', '.settings-nav-item');
    const preferenceReads = () => evaluate(`performance.getEntriesByType('resource').filter(e =>
      e.name.endsWith('/api/notification-preferences') && e.responseStatus === 200).length`);
    await until(async () => await preferenceReads() > 0, 'workspace preference preload');
    const preloaded = await preferenceReads();
    await evaluate(`[...document.querySelectorAll('.settings-nav-item')].find(el => el.textContent.trim() === '通知设置').click()`);
    const preferencesPath = '/settings?section=notifications';
    const sound = '.settings-content [aria-label="消息提示音"]';
    await waitForPage(preferencesPath, 'select[aria-label="选择发件账户"] option[value="77"]');
    await until(async () => await preferenceReads() > preloaded, 'fresh settings read after profile navigation');
    assert(await has(`${sound}[aria-checked="false"]`));
    await click(sound);
    await until(() => has(`${sound}[aria-checked="true"]:not(:disabled)`), 'saved notification sound preference');
    await open(preferencesPath, `${sound}[aria-checked="true"]`);
    console.log('Notification settings OK: channels, save and reload via Spring Boot and H2');
  } else {
  await open('/login', '.login-input input');
  assert.equal(await font('.login-input input'), 14);
  await open('/register', '.login-input input');
  assert.equal(await font('.login-input input'), 14);
  await evaluate(`localStorage.setItem('token','typography-fixture');sessionStorage.setItem('studyflow.knowledge.chat.sample','sample')`);
  const appearance = '/settings?section=appearance';
  await open(appearance, sizeControl);
  let resumeOverview;
  overviewFailure = true;
  pauseOverview = new Promise(resolve => { resumeOverview = resolve; });
  await open('/dashboard', '.focus-progress[aria-busy="true"] [role=status]');
  try {
    await until(() => overviewRequests > 0, 'dashboard overview request reaches the fixture');
  } finally {
    resumeOverview(); pauseOverview = null;
  }
  await until(() => has('.focus-progress [role=alert] button'), `progress request fails with retry (${overviewRequests} requests)`);
  assert.equal(await has('.progress-ring'), false);
  overviewFailure = false;
  await click('.focus-progress [role=alert] button');
  for (const [planned, completed, ring, label] of [
    [0, 0, '0', '今日暂无学习任务'], [5, 0, '0/5', '0/5 项'],
    [5, 2, '2/5', '40%'], [4, 4, '4/4', '今日任务已完成'],
  ]) {
    overview = { planned, completed };
    if (planned) await open('/dashboard', '.progress-ring');
    await until(() => evaluate(`document.querySelector('.progress-ring span')?.textContent.trim() === ${js(ring)} && document.querySelector('.focus-progress').textContent.includes(${js(label)})`), `today progress ${ring}`);
    assert.equal(await evaluate(`document.querySelector('.study-target + progress').value`), 25);
    if (completed === 2) assert(await evaluate(`document.body.textContent.includes('本周计划 2/5 项') && document.body.textContent.includes('本周实际完成3项')`));
  }
  console.log('Dashboard browser OK: loading, retry, 0, 0/5, 2/5, complete and independent time target');
  await open(appearance, sizeControl);
  const routes = {
    '/dashboard': '.dashboard-intro h2', '/learning': '.learn-hero h1', '/chat': '.chat-workspace', '/knowledge': '.knowledge-heading h2',
    '/recording': '.recording-heading h2', '/ocr': '.ocr-page-title h1', '/notes': '.nt-title-input',
    '/bot': '.bot-title-line h2', '/scheduler': '.tasks-head h2', '/notifications': '.nf-title-line h2',
    '/mail': '.mail-page h2', '/providers': '.provider-sidebar-head h2', '/settings': '.settings-page-intro h2',
  };
  const secondary = ['/dashboard', '/learning', '/recording', '/ocr', '/bot', '/notifications', '/mail', '/providers'];
  const referenceSizes = new Map();
  const result = [];
  for (const size of [12, 14, 16, 18, 20]) {
    await ui(size);
    await until(async () => await font('html') === size, `root ${size}px`);
    const row = { ui: await font('html'), nav: await font('.nav-item') };
    const checkScale = async selector => {
      const measured = await font(selector);
      if (size === 12) referenceSizes.set(selector, measured / size);
      else near(measured, referenceSizes.get(selector) * size);
      return measured;
    };
    row.settings = await checkScale(routes['/settings']);
    for (const route of secondary) {
      await nav(route, routes[route]);
      row[route.slice(1)] = await checkScale(routes[route]);
    }
    await nav('/scheduler', '.task-table td');
    row.cell = await font('.task-table td');
    row.heading = await font('.task-table th');
    row.stat = await font('.task-stat-copy strong');
    near(row.heading, size * 13 / 14); near(row.stat, size * 26 / 14);
    await nav('/knowledge', '.knowledge-base-card');
    row.card = await font('.knowledge-base-card > p');
    await open('/knowledge/sample?doc=doc', '.kb-preview article p');
    row.document = await font('.kb-preview article p');
    near(await font('.kb-assistant select'), size);
    await until(() => has('.kb-feed .markdown-body'), 'knowledge answer');
    near(await font('.kb-feed .markdown-body'), 16);
    near(await font('.kb-feed article.user p'), 16);
    await nav('/notes', '.nt-preview .markdown-body p');
    row.note = await font('.nt-preview .markdown-body p');
    assert.equal(await has('.nt-source-editor textarea'), false);
    await nav('/chat', '.message-content .chat-reading');
    row.chat = await font('.message-content .chat-reading');
    row.user = await font('.user-message-bubble .chat-reading');
    for (const key of ['nav', 'cell', 'card', 'note', 'document']) assert.ok(Math.abs(row[key] - size) <= .02, `${key}: ${row[key]} != ${size}`);
    for (const key of ['chat', 'user']) near(row[key], 16);
    result.push(row);
    await open(appearance, sizeControl);
    assert.equal(await font('html'), size);
  }
  console.table(result);

  const css = (selector, property) => evaluate(`getComputedStyle(document.querySelector(${js(selector)})).getPropertyValue(${js(property)}).trim()`);
  const normalPadding = parseFloat(await css('.nav-item', 'padding-top'));
  const defaultAccent = await css('html', '--accent');
  await set(chatControl, 20, 'change');
  await click('.accent-picker button:not(.active)');
  assert.notEqual(await css('html', '--accent'), defaultAccent);
  await click('.theme-dark');
  await click(switchAt(3));
  assert.ok(parseFloat(await css('.nav-item', 'padding-top')) < normalPadding);
  await click(switchAt(2));
  await click(switchAt(1));
  const readAppearance = () => evaluate(`(({theme,compact,motion})=>({theme,compact,motion,collapsed:!!document.querySelector('.is-collapsed'),accent:document.documentElement.style.getPropertyValue('--accent-choice')}))(document.documentElement.dataset)`);
  await until(async () => (await readAppearance()).motion === 'off', 'device appearance');
  const customized = await readAppearance();
  assert.deepEqual({ ...customized, accent: undefined }, { theme: 'dark', compact: 'true', motion: 'off', collapsed: true, accent: undefined });
  assert.notEqual(customized.accent, '#5c70e8');
  near(parseFloat(await css('.app-sidebar', 'transition-duration')), .00001);
  await nav('/chat', '.message-content .chat-reading');
  near(await font('.message-content .chat-reading pre code'), 17.5);
  near(await font('.message-content .chat-reading table'), 17.5);
  near(await font('.message-content .chat-reading .katex'), 21);
  near(await font('.user-message-bubble .chat-reading'), 20);
  await click('.model-selector');
  await until(() => has('.model-selector-search input'), 'model dropdown');
  near(await font('.model-selector-search input'), 20 * 13 / 14);
  await open('/knowledge/sample?doc=doc&chunk=chunk', '.kb-feed .markdown-body');
  near(await font('.kb-feed .markdown-body'), 20);
  const preview = '.kb-preview #kb-chunk.highlight';
  await until(() => has(`${preview} .markdown-body`), 'Markdown citation preview');
  for (const selector of ['h1', 'p strong', 'ol li strong', '.markdown-table td', 'pre code', '.katex']) {
    assert(await has(`${preview} .markdown-body ${selector}`), `Missing Markdown element: ${selector}`);
  }
  await click('.kb-preview-toggle');
  assert(await evaluate(`document.querySelector('${preview} > p').textContent.includes('**结论：看不到。**')`));
  await click('.kb-preview-toggle');
  assert(await has(`${preview} .markdown-body table`));
  await nav('/notes', '.nt-segment button');
  await click('.nt-segment button:nth-child(2)');
  near(await font('.nt-source-editor textarea'), 20);
  near(await font('.nt-preview .markdown-body p'), 20);
  await nav('/scheduler', '.task-button-primary');
  await click('.task-button-primary');
  await until(() => has('.task-drawer input'), 'task dialog');
  near(await font('.task-drawer input'), 20);
  await until(() => evaluate(`document.querySelector('.task-preview').textContent.includes('Pacific/Honolulu') && document.querySelector('.task-preview').textContent.includes('2026-12-31 12:01')`), 'saved zone preview');
  await open(appearance, sizeControl);
  assert.deepEqual(await readAppearance(), customized);
  await ui(12);
  await nav('/chat', '.message-content .chat-reading');
  near(await font('.nav-item'), 12);
  near(await font('.message-content .chat-reading'), 20);
  await open(appearance, sizeControl);
  await click('.theme-light');
  await until(async () => (await readAppearance()).theme === 'light', 'light theme');
  await click('.reset-appearance');
  await until(async () => await font('html') === 14, 'reset');
  assert.equal(await evaluate(`document.querySelector(${js(chatControl)}).value`), '16');
  assert.equal((await readAppearance()).collapsed, false);
  await ui(20);
  const overflow = [];
  for (const [width, height] of [[1920,1080],[1366,768],[1024,768],[768,1024],[360,800],[390,844]]) {
    await viewport(width, width <= 390, height);
    for (const [route, selector] of Object.entries({ ...routes, '/profile': '.pf-stat-pair' })) {
      if (route === '/profile') await open(route, selector); else await nav(route, selector);
      await delay(180);
      assert.deepEqual(await evaluate(`[location.pathname, innerWidth, innerHeight]`), [route, width, height]);
      const info = await evaluate(`({outer:document.documentElement.scrollWidth,view:document.documentElement.clientWidth,zoom:getComputedStyle(document.documentElement).zoom,transform:getComputedStyle(document.documentElement).transform})`);
      assert.equal(info.zoom, '1'); assert.equal(info.transform, 'none');
      if (info.outer > info.view + 1) overflow.push({ width, route, ...info });
    }
    console.log(`Viewport ${width}x${height}: ${Object.keys(routes).length + 1} routes checked`);
  }
  console.table(overflow);
  assert.deepEqual(overflow, [], 'page-level horizontal overflow');
  assert(await evaluate(`(() => {
    const pairs = [...document.querySelectorAll('.pf-stat:first-child .pf-stat-pair')];
    return pairs.length === 2 && pairs[0].textContent.trim() === (20576).toLocaleString() + ' 小时' && pairs[1].textContent.trim() === '2 分钟';
  })()`));
  assert(await evaluate(`Array.from(document.querySelectorAll('.pf-stat-pair')).every(el => getComputedStyle(el).whiteSpace === 'nowrap' && el.getBoundingClientRect().right <= el.closest('.pf-card').getBoundingClientRect().right)`));
  console.log('Profile browser OK: 20px UI at 390px keeps large numbers and units together inside cards');
  await click('.pf-stat-link');
  await until(() => evaluate(`location.pathname === '/learning' && document.querySelector('.learn-filters select').value === 'COMPLETED'`), 'completed task filter');
  await until(() => has('.learn-hero .learn-primary:not(:disabled)'), 'learning statistics');
  await click('.learn-hero .learn-primary');
  await until(() => has('.learn-dialog[open] input[required]'), 'new task dialog');
  near(await font('.learn-dialog input[required]'), 20);
  assert(await evaluate(`document.querySelector('.learn-dialog').getBoundingClientRect().right <= document.documentElement.clientWidth`));
  await send('Input.dispatchKeyEvent', { type: 'rawKeyDown', key: 'Escape', code: 'Escape', windowsVirtualKeyCode: 27 });
  await send('Input.dispatchKeyEvent', { type: 'keyUp', key: 'Escape', code: 'Escape', windowsVirtualKeyCode: 27 });
  await until(async () => !(await has('.learn-dialog[open]')), 'Escape closes the task dialog');
  await click('.learn-tabs button:nth-child(3)');
  await until(() => has('.learn-week [aria-label="2 项有效任务"]'), 'learning calendar counts');
  await click('.learn-hero .learn-button:not(.learn-primary)');
  await until(() => has('.learn-dialog[open] textarea[required]'), 'AI generation form');
  near(await font('.learn-dialog textarea'), 20);
  await click('.learn-dialog [aria-label="关闭"]');
  console.log('Learning browser OK: profile filter, mobile dialog, Escape, calendar and AI settings');
  await open('/knowledge/sample?doc=doc', '.kb-space.preview .kb-preview article p');
  near(await font('.kb-preview article p'), 20);
  assert(await evaluate(`Array.from(document.querySelectorAll('.kb-preview, .kb-preview article')).every(el => el.scrollWidth <= el.clientWidth + 1)`));
  await click('.kb-mobile button:nth-child(3)');
  assert.equal(await css('.kb-assistant', 'display'), 'flex');
  near(await font('.kb-assistant .chat-reading'), 16);
  await evaluate(`localStorage.removeItem('token')`);
  for (const route of ['/login', '/register']) {
    await open(route, '.login-input input');
    near(await font('.login-input input'), 20);
  }
  }
  console.log('Browser diagnostics:', JSON.stringify(diagnostics));
  assert.equal(diagnostics.exceptions, 0, 'unexpected browser exception');
  assert.equal(diagnostics.consoleErrors, 0, 'unexpected console error');
} finally {
  socket?.close();
  chrome?.kill();
  await server.close();
}
