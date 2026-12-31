import assert from 'node:assert/strict';
import { test } from 'node:test';
import { build } from 'esbuild';

// Compile the actual TypeScript modules in memory. No generated app files,
// external API calls, test framework dependency, or production fixtures.
const compiled = await build({
  stdin: {
    contents: `export { greetingForHour } from './src/modules/chat/utils/greeting.ts';
      export { getCurrentWeather, requestWeatherLocation } from './src/modules/chat/services/weather.service.ts';
      export { useChatConversations } from './src/modules/chat/composables/useChatConversations.ts';
      export { createRenderer, nextTick, h } from 'vue';`,
    resolveDir: process.cwd()
  },
  bundle: true, write: false, platform: 'node', format: 'esm', mainFields: ['module', 'main'],
  alias: { '@': `${process.cwd()}/src` }, define: { 'import.meta.env.VITE_API_BASE_URL': '""', 'import.meta.env.VITE_AI_MODE': '"demo"' }
});
const api = await import(`data:text/javascript;base64,${Buffer.from(compiled.outputFiles[0].text).toString('base64')}`);

test('local greeting covers all 24 hours and every transition', () => {
  const expected = ['夜深了','夜深了','夜深了','夜深了','夜深了','早上好','早上好','早上好','早上好','上午好','上午好','上午好','中午好','中午好','下午好','下午好','下午好','下午好','晚上好','晚上好','晚上好','晚上好','晚上好','夜深了'];
  assert.deepEqual(Array.from({ length: 24 }, (_, hour) => api.greetingForHour(hour)), expected);
});

test('weather contract validates responses, caches for 20 minutes, and coalesces requests', async () => {
  const originalFetch = globalThis.fetch;
  const originalStorage = globalThis.localStorage;
  const originalNow = Date.now;
  let now = originalNow();
  let calls = 0;
  let requestUrl = '';
  let mode = 'valid';
  let token = 'test-only-token';
  globalThis.localStorage = { getItem: () => token };
  Date.now = () => now;
  globalThis.fetch = async (url, options) => {
    calls++; requestUrl = url;
    assert.equal(options.headers.Authorization, `Bearer ${token}`);
    assert.ok(options.signal);
    if (mode === 'unavailable') return { ok: false };
    const observedAt = new Date(mode === 'stale' ? now - 61 * 60_000 : now).toISOString();
    return { ok: true, json: async () => ({ success: true, data: {
      city: '杭州', temperature: 20, description: '多云', condition: mode === 'unknown' ? 'unknown' : 'partly-cloudy',
      demo: mode === 'demo' ? true : undefined,
      isDay: false, observedAt, temperatureMax: 25, temperatureMin: 15, unit: new URL(url, 'http://localhost').searchParams.get('unit'),
      updatedAt: new Date(now).toISOString()
    } }) };
  };
  try {
    const query = { city: '杭州', unit: 'celsius' };
    const [first, second] = await Promise.all([api.getCurrentWeather(query), api.getCurrentWeather(query)]);
    assert.equal(calls, 1);
    assert.equal(first, second);
    assert.equal(first.demo, undefined);
    assert.equal(first.isDay, false);
    assert.equal(requestUrl, '/api/weather/current?unit=celsius');
    await api.getCurrentWeather(query);
    assert.equal(calls, 1);
    now += 21 * 60_000;
    await api.getCurrentWeather(query);
    assert.equal(calls, 2);
    await api.getCurrentWeather({ ...query, unit: 'fahrenheit' });
    assert.equal(calls, 3, 'units must use separate cache entries');
    await api.getCurrentWeather({ ...query, cityCode: '330100' });
    assert.equal(calls, 4, 'a changed geocoding identity must invalidate the city entry');
    token = 'another-session';
    await api.getCurrentWeather(query);
    assert.equal(calls, 5, 'a new account never reuses the previous city cache');
    mode = 'demo'; await assert.rejects(api.getCurrentWeather({ ...query, locationUpdatedAt: 'demo' }));
    mode = 'unknown'; await assert.rejects(api.getCurrentWeather({ ...query, locationUpdatedAt: 'unknown' }));
    mode = 'stale'; await assert.rejects(api.getCurrentWeather({ ...query, locationUpdatedAt: 'stale' }));
    mode = 'unavailable'; await assert.rejects(api.getCurrentWeather({ ...query, city: 'offline' }));
    await assert.rejects(api.getCurrentWeather({ city: '', unit: 'celsius' }));
  } finally {
    globalThis.fetch = originalFetch;
    if (originalStorage === undefined) delete globalThis.localStorage;
    else globalThis.localStorage = originalStorage;
    Date.now = originalNow;
  }
});

test('location is requested once only on explicit invocation and denial is handled', async () => {
  const descriptor = Object.getOwnPropertyDescriptor(globalThis, 'navigator');
  let calls = 0;
  Object.defineProperty(globalThis, 'navigator', { configurable: true, value: {
    geolocation: { getCurrentPosition(_success, error, options) { calls++; assert.equal(options.enableHighAccuracy, false); error({ code: 1 }); } }
  } });
  try { assert.equal(calls, 0); await assert.rejects(api.requestWeatherLocation(), /手动输入城市/); assert.equal(calls, 1); }
  finally { if (descriptor) Object.defineProperty(globalThis, 'navigator', descriptor); else delete globalThis.navigator; }
});

test('demo replies stay in the originating conversation and stopping cancels the pending reply', async () => {
  const originalWindow = globalThis.window;
  const timers = new Map();
  let sequence = 0;
  globalThis.window = { setTimeout: callback => { const id = ++sequence; timers.set(id, callback); return id; }, clearTimeout: id => timers.delete(id) };
  const renderer = api.createRenderer({
    createElement: () => ({}), insert() {}, remove() {}, patchProp() {}, setElementText() {},
    createText: () => ({}), createComment: () => ({}), setText() {}, setComment() {}, parentNode: () => null, nextSibling: () => null
  });
  let chat;
  const app = renderer.createApp({ setup() { chat = api.useChatConversations(); return () => api.h('div'); } });
  app.mount({});
  function flush() { for (const callback of [...timers.values()]) callback(); }
  try {
    chat.draft.value = 'first conversation';
    chat.sendDemo('Model A');
    assert.equal(chat.messages.value.length, 1);
    chat.currentId.value = 'today-2';
    flush();
    assert.equal(chat.messages.value.length, 0, 'reply must not leak into another conversation');
    chat.currentId.value = 'today-1';
    assert.equal(chat.messages.value.length, 2);
    assert.equal(chat.messages.value[1].model, 'Model A');
    chat.currentId.value = 'today-2';
    chat.draft.value = 'cancel this reply';
    chat.sendDemo('Model B');
    assert.equal(chat.isSending.value, true);
    chat.stopGeneration(); flush();
    assert.equal(chat.messages.value.length, 1);
    assert.equal(chat.isSending.value, false);
    chat.draft.value = 'draft retained';
    chat.currentId.value = 'today-1';
    assert.equal(chat.draft.value, '');
    chat.currentId.value = 'today-2';
    assert.equal(chat.draft.value, 'draft retained');
    chat.sendDemo('Model C');
    chat.deleteConversation('today-2'); flush();
    assert.notEqual(chat.currentId.value, 'today-2');
    for (const item of [...chat.conversations.value]) chat.deleteConversation(item.id);
    assert.equal(chat.conversations.value.length, 1);
    assert.equal(chat.current.value.title, '新对话');
    assert.equal(chat.messages.value.length, 0);
    chat.draft.value = 'cleanup on unmount'; chat.sendDemo();
    app.unmount(); assert.equal(timers.size, 0);
  } finally {
    app.unmount();
    if (originalWindow === undefined) delete globalThis.window;
    else globalThis.window = originalWindow;
  }
});
