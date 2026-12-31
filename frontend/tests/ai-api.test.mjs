import assert from 'node:assert/strict';
import { test } from 'node:test';
import { build } from 'esbuild';

const output = await build({ stdin: { contents: `export { streamChat, chatApi } from './src/modules/chat/api/chat.api.ts';
  export { providerApi, modelBody, providerBody } from './src/modules/provider/api/provider.api.ts';
  export { imageApi } from './src/modules/chat/api/images.api.ts';
  export { supports,routeFor } from './src/modules/provider/utils/routing.ts';
  export { requestUrl } from './src/modules/provider/utils/api-url.ts';`, resolveDir: process.cwd() }, bundle: true, write: false, platform: 'node', format: 'esm', alias: { '@': `${process.cwd()}/src` }, define: { 'import.meta.env.VITE_API_BASE_URL': '"/api"' } });
const api = await import(`data:text/javascript;base64,${Buffer.from(output.outputFiles[0].text).toString('base64')}`);

test('image generation, visual understanding, editing and unknown protocols stay separate', () => {
  const image={enabled:true,routing:api.routeFor('image')};
  const vision={enabled:true,routing:api.routeFor('vision')};
  assert.equal(api.supports(image,'generate'),true);
  assert.equal(api.supports(image,'chat'),false);
  assert.equal(api.supports(image,'edit'),false);
  assert.equal(api.supports(vision,'generate'),false);
  assert.equal(api.supports(vision,'vision'),true);
  assert.equal(api.supports({...image,enabled:false},'generate'),false);
  assert.equal(api.supports({enabled:true,routing:api.routeFor('unknown')},'chat'),false);
  assert.equal(api.requestUrl('https://models.test/v1/v1/chat/completions/','OPENAI_IMAGE_GENERATIONS'),'https://models.test/v1/images/generations');
  assert.equal(api.requestUrl('https://models.test/v1/images/generations','OPENAI_IMAGE_EDITS'),'https://models.test/v1/images/edits');
  assert.equal(api.requestUrl('https://models.test/v1','OPENAI_IMAGE_EDITS','https://other.test'), '');
});

test('image submission uses authenticated JSON or multipart and never chat SSE', async () => {
  const original=globalThis.fetch, storage=globalThis.localStorage;
  const calls=[];
  globalThis.localStorage={getItem:()=> 'fixture'};
  globalThis.fetch=async (url,options)=>{calls.push({url,...options});return Response.json({success:true,data:{id:'task'}});};
  try {
    const request={modelConfigId:'model',conversationId:'conversation',prompt:'edit',parameters:{size:'',n:1}};
    await api.imageApi.submit(request);
    await api.imageApi.submit(request,{files:[new Blob(['file'])],mask:new Blob(['mask'])});
    assert.deepEqual(calls.map(c=>c.url),['/api/ai/images/generations','/api/ai/images/edits']);
    assert.equal(calls[0].headers.Authorization,'Bearer fixture');
    assert.deepEqual(JSON.parse(calls[0].body).parameters,{n:1});
    assert.equal(calls[1].headers['Content-Type'],undefined);
    assert.equal(await calls[1].body.get('request').text(),calls[0].body);
    assert.equal(await calls[1].body.get('image').text(),'file');
    assert.equal(await calls[1].body.get('mask').text(),'mask');
  } finally { globalThis.fetch=original;if(storage===undefined)delete globalThis.localStorage;else globalThis.localStorage=storage; }
});

test('authenticated POST SSE parses fragmented UTF-8, CRLF, comments and terminal events', async () => {
  const original = globalThis.fetch;
  const received = [];
  const bytes = new TextEncoder().encode(': heartbeat\r\nevent: start\r\ndata: {"taskId":"task-1","messageId":"reply"}\r\n\r\nevent: delta\r\ndata: {"content":"你好，世界\\n```ts"}\r\n\r\nevent: done\r\ndata: {"status":"completed"}\r\n\r\n');
  globalThis.fetch = async (url, options) => {
    assert.equal(url, '/api/chat/stream');
    assert.equal(options.method, 'POST');
    assert.equal(options.headers.Authorization, 'Bearer fixture-token');
    assert.deepEqual(JSON.parse(options.body), { conversationId: 'c', content: 'Hello' });
    return new Response(new ReadableStream({ start(controller) { for (let i = 0; i < bytes.length; i++) controller.enqueue(bytes.slice(i, i + 1)); controller.close(); } }), { headers: { 'Content-Type': 'text/event-stream; charset=utf-8' } });
  };
  try {
    await api.streamChat('/stream', { conversationId: 'c', content: 'Hello' }, 'fixture-token', new AbortController().signal, (name, data) => received.push({ name, data }));
    assert.deepEqual(received.map(v => v.name), ['start', 'delta', 'done']);
    assert.equal(received[1].data.content, '你好，世界\n```ts');
  } finally { globalThis.fetch = original; }
});

test('SSE reports HTTP errors and EOF without a terminal event', async () => {
  const original = globalThis.fetch;
  try {
    globalThis.fetch = async () => new Response(JSON.stringify({ message: '模型已停用' }), { status: 409, headers: { 'Content-Type': 'application/json' } });
    await assert.rejects(api.streamChat('/stream', {}, 'test', new AbortController().signal, () => {}), /模型已停用/);
    globalThis.fetch = async () => new Response('event: delta\ndata: {"content":"partial"}\n\n', { headers: { 'Content-Type': 'text/event-stream' } });
    await assert.rejects(api.streamChat('/stream', {}, 'test', new AbortController().signal, () => {}), /连接已中断/);
  } finally { globalThis.fetch = original; }
});

test('provider adapters preserve unknown capabilities and never send masked keys as new secrets', () => {
  const model = api.modelBody({ providerId: 'p', modelId: 'id', displayName: 'name' });
  assert.equal(model.supportsVision, null);
  const provider = api.providerBody({ id: 'p', name: 'Name', maskedApiKey: '••••••••', baseUrl: 'https://models.test/v1' });
  assert.equal('apiKey' in provider, false);
  assert.equal(api.requestUrl('https://models.test', 'openai-chat-completions'), 'https://models.test/v1/chat/completions');
  assert.equal(api.requestUrl('https://models.test/v1/', 'openai-responses'), 'https://models.test/v1/responses');
  assert.equal(api.requestUrl('not a URL', 'openai-responses'), '');
});

test('remote chat updates text incrementally and keeps a reply in its originating conversation', async () => {
  const originalFetch = globalThis.fetch, originalStorage = globalThis.localStorage;
  globalThis.localStorage = { getItem: () => 'fixture-session' };
  let streamController;
  const encode = value => new TextEncoder().encode(value);
  const first = { id: 'conversation-one', title: 'First', pinned: false, updatedAt: new Date().toISOString() };
  const second = { ...first, id: 'conversation-two', title: 'Second' };
  const saved = { 'conversation-one': [], 'conversation-two': [] };
  const response = data => new Response(JSON.stringify({ success: true, data }), { headers: { 'Content-Type': 'application/json' } });
  globalThis.fetch = async (url, options = {}) => {
    if (url === '/api/chat/stream') {
      assert.deepEqual(JSON.parse(options.body), { conversationId: first.id, modelConfigId: 'model-1', content: 'Question' });
      return new Response(new ReadableStream({ start(controller) { streamController = controller; controller.enqueue(encode('event: start\ndata: {"taskId":"task-1","messageId":"reply-1","learningProfileApplied":true}\n\nevent: delta\ndata: {"content":"部分"}\n\n')); } }), { headers: { 'Content-Type': 'text/event-stream' } });
    }
    if (url.startsWith('/api/chat/conversations?')) return response({ items: [first, second], total: 2 });
    const id = url.includes('conversation-two') ? 'conversation-two' : 'conversation-one';
    if (url.includes('/messages?')) return response({ items: saved[id], total: saved[id].length });
    throw new Error(`Unexpected request ${url} ${options.method}`);
  };
  const compiled = await build({ stdin: { contents: `export { useRemoteChatConversations } from './src/modules/chat/composables/useRemoteChatConversations.ts'; export { createRenderer, h, nextTick } from 'vue';`, resolveDir: process.cwd() }, bundle: true, write: false, platform: 'node', format: 'esm', mainFields: ['module', 'main'], alias: { '@': `${process.cwd()}/src` }, define: { 'import.meta.env.VITE_API_BASE_URL': '"/api"' } });
  const remote = await import(`data:text/javascript;base64,${Buffer.from(compiled.outputFiles[0].text).toString('base64')}`);
  const renderer = remote.createRenderer({ createElement: () => ({}), insert() {}, remove() {}, patchProp() {}, setElementText() {}, createText: () => ({}), createComment: () => ({}), setText() {}, setComment() {}, parentNode: () => null, nextSibling: () => null });
  let chat;
  const app = renderer.createApp({ setup() { chat = remote.useRemoteChatConversations(); return () => remote.h('div'); } });
  const until = async predicate => { for (let n = 0; n < 100 && !predicate(); n++) await new Promise(resolve => setTimeout(resolve, 5)); assert.ok(predicate(), 'state should settle'); };
  try {
    app.mount({}); await until(() => chat.currentId.value === first.id);
    chat.draft.value = 'Question'; const sending = chat.sendDemo('model-1');
    await until(() => chat.messages.value.at(-1)?.text === '部分');
    assert.equal(chat.messages.value.at(-1).learningProfileApplied, true);
    assert.equal(chat.isSending.value, true);
    chat.currentId.value = second.id; await remote.nextTick();
    assert.equal(chat.messages.value.length, 0);
    saved[first.id] = [{ id: 'user-1', role: 'user', content: 'Question', status: 'completed' }, { id: 'reply-1', role: 'assistant', content: '部分完成', status: 'completed', modelName: 'Fixture' }];
    streamController.enqueue(encode('event: delta\ndata: {"content":"完成"}\n\nevent: done\ndata: {"status":"completed"}\n\n')); streamController.close();
    await sending;
    assert.equal(chat.currentId.value, second.id); assert.equal(chat.messages.value.length, 0);
    chat.currentId.value = first.id; await until(() => chat.messages.value.at(-1)?.text === '部分完成');
    assert.equal(chat.messages.value.at(-1).learningProfileApplied, true);
    assert.equal(chat.messages.value[0].learningProfileApplied, false);
    assert.equal(chat.isSending.value, false);
  } finally { app.unmount(); globalThis.fetch = originalFetch; if (originalStorage === undefined) delete globalThis.localStorage; else globalThis.localStorage = originalStorage; }
});
