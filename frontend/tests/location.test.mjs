import assert from 'node:assert/strict';
import { test } from 'node:test';
import { build } from 'esbuild';

const output = await build({
  stdin: {
    contents: `export { locationApi } from './src/modules/location/api/location.api.ts';
    export {
      GeolocationFailure,
      geolocationSupported,
      locateCurrentCity,
      requestCurrentPosition,
      secureGeolocationContext
    } from './src/modules/location/services/geolocation.service.ts';`,
    resolveDir: process.cwd()
  },
  bundle: true,
  write: false,
  platform: 'node',
  format: 'esm',
  alias: { '@': `${process.cwd()}/src` },
  define: { 'import.meta.env.VITE_API_BASE_URL': '"/api"' }
});
const location = await import(`data:text/javascript;base64,${Buffer.from(output.outputFiles[0].text).toString('base64')}`);

async function withBrowser(browser, run) {
  const navigatorDescriptor = Object.getOwnPropertyDescriptor(globalThis, 'navigator');
  const windowDescriptor = Object.getOwnPropertyDescriptor(globalThis, 'window');
  const storageDescriptor = Object.getOwnPropertyDescriptor(globalThis, 'localStorage');
  Object.defineProperty(globalThis, 'navigator', { configurable: true, value: browser.navigator });
  Object.defineProperty(globalThis, 'window', { configurable: true, value: browser.window });
  Object.defineProperty(globalThis, 'localStorage', { configurable: true, value: browser.storage || { getItem: () => 'location-test-token' } });
  try {
    await run();
  } finally {
    for (const [name, descriptor] of [['navigator', navigatorDescriptor], ['window', windowDescriptor], ['localStorage', storageDescriptor]]) {
      if (descriptor) Object.defineProperty(globalThis, name, descriptor);
      else delete globalThis[name];
    }
  }
}

const secureWindow = { isSecureContext: true, location: { protocol: 'https:', hostname: 'studyflow.example', origin: 'https://studyflow.example' } };

test('personal AMap credentials are write-only, cannot be redirected, and require HTTPS or loopback', async () => {
  const original = globalThis.fetch;
  const calls = [];
  globalThis.fetch = async (url, options) => {
    calls.push({ url, options });
    return Response.json({ success: true, data: { personalConfigured: options.method === 'PUT', systemConfigured: false } });
  };
  try {
    const key = 'local-fixture-amap-01';
    await withBrowser({ navigator: {}, window: { location: new URL('http://studyflow.example') } }, async () => {
      await assert.rejects(location.locationApi.saveAmapKey(key), /HTTPS/);
    });
    assert.equal(calls.length, 0);
    for (const window of [secureWindow, { location: new URL('http://localhost:5173') }]) {
      await withBrowser({ navigator: {}, window }, async () => {
        await assert.rejects(location.locationApi.saveAmapKey('bad'), /完整/);
        await location.locationApi.amapKeyStatus();
        await location.locationApi.saveAmapKey(` ${key} `);
        await location.locationApi.removeAmapKey();
      });
      const [read, write, remove] = calls.splice(0);
      assert.equal(read.options.body, undefined);
      assert.equal(write.url, '/api/location/amap-key');
      assert.equal(write.options.method, 'PUT');
      assert.equal(write.options.redirect, 'error');
      assert.deepEqual(JSON.parse(write.options.body), { key });
      assert.equal(remove.options.method, 'DELETE');
      assert.equal(remove.options.body, undefined);
    }
  } finally { globalThis.fetch = original; }
});

test('never submits pending coordinates under a different account or outside valid ranges', async () => {
  const original = globalThis.fetch;
  let token = 'first';
  let requests = 0;
  globalThis.fetch = async () => { requests++; throw new Error('unexpected request'); };
  try {
    await withBrowser({
      window: secureWindow, storage: { getItem: () => token },
      navigator: geolocationWith(({ success }) => {
        token = 'second';
        success({ coords: { latitude: 1, longitude: 2 } });
      })
    }, async () => assert.rejects(location.locateCurrentCity(), /登录状态已更改/));
    await withBrowser({ window: secureWindow, navigator: geolocationWith(({ success }) => {
      success({ coords: { latitude: 1, longitude: -181 } });
    }) }, async () => assert.rejects(location.locateCurrentCity(), /无法获取当前位置/));
    assert.equal(requests, 0);
  } finally {
    globalThis.fetch = original;
  }
});

function geolocationWith(behaviour) {
  let calls = 0;
  return {
    get calls() { return calls; },
    geolocation: {
      getCurrentPosition(success, error, options) {
        calls++;
        behaviour({ success, error, options });
      }
    }
  };
}

test('checks API support and secure context before requesting a position', async () => {
  await withBrowser({ navigator: {}, window: secureWindow }, async () => {
    assert.equal(location.geolocationSupported(), false);
    await assert.rejects(location.requestCurrentPosition(), error =>
      error instanceof location.GeolocationFailure && error.code === 'UNSUPPORTED' && error.message.includes('不支持定位'));
  });

  const unsupportedContext = { isSecureContext: false, location: { protocol: 'http:', hostname: 'studyflow.example' } };
  const geolocation = geolocationWith(() => assert.fail('must not request permission in an insecure context'));
  await withBrowser({ navigator: { geolocation: geolocation.geolocation }, window: unsupportedContext }, async () => {
    assert.equal(location.secureGeolocationContext(), false);
    await assert.rejects(location.requestCurrentPosition(), error =>
      error instanceof location.GeolocationFailure && error.code === 'INSECURE_CONTEXT' && error.message.includes('HTTPS'));
  });

  const localhost = { isSecureContext: true, location: { protocol: 'http:', hostname: 'localhost' } };
  await withBrowser({ navigator: {}, window: localhost }, async () => {
    assert.equal(location.secureGeolocationContext(), true);
  });
});

test('reports blocked permission, denial, timeout and unavailable position in Chinese', async () => {
  const blocked = geolocationWith(() => assert.fail('denied permission must not invoke geolocation'));
  await withBrowser({
    navigator: { permissions: { query: async () => ({ state: 'denied' }) }, geolocation: blocked.geolocation },
    window: secureWindow
  }, async () => {
    await assert.rejects(location.requestCurrentPosition(), error =>
      error instanceof location.GeolocationFailure && error.code === 'PERMISSION_BLOCKED' && error.message.includes('浏览器设置'));
    assert.equal(blocked.calls, 0);
  });

  for (const [code, expectedCode, message] of [
    [1, 'PERMISSION_DENIED', '拒绝定位权限'],
    [2, 'POSITION_UNAVAILABLE', '无法获取当前位置'],
    [3, 'TIMEOUT', '定位请求超时']
  ]) {
    const browser = geolocationWith(({ error, options }) => {
      assert.equal(options.enableHighAccuracy, false);
      assert.equal(options.timeout, 12_000);
      error({ code, message: '' });
    });
    await withBrowser({ navigator: { geolocation: browser.geolocation }, window: secureWindow }, async () => {
      await assert.rejects(location.requestCurrentPosition(), error =>
        error instanceof location.GeolocationFailure && error.code === expectedCode && error.message.includes(message));
    });
  }
});

test('coalesces concurrent location requests, persists the city and never sends coordinates elsewhere', async () => {
  const originalFetch = globalThis.fetch;
  let positionSuccess;
  let fetchCount = 0;
  let request;
  const browser = geolocationWith(({ success }) => { positionSuccess = success; });
  globalThis.fetch = async (url, options) => {
    fetchCount++;
    request = { url, options };
    return new Response(JSON.stringify({ success: true, data: {
      country: '中国', countryCode: 'CN', province: '云南省', city: '昆明市', cityCode: '530100',
      timezone: 'Asia/Shanghai', source: 'GEOLOCATION', locationUpdatedAt: new Date().toISOString()
    } }), { status: 200, headers: { 'Content-Type': 'application/json' } });
  };
  try {
    await withBrowser({ navigator: { permissions: { query: async () => ({ state: 'granted' }) }, geolocation: browser.geolocation }, window: secureWindow }, async () => {
      const first = location.locateCurrentCity();
      const second = location.locateCurrentCity();
      assert.equal(first, second);
      await new Promise(resolve => setTimeout(resolve, 0));
      assert.equal(browser.calls, 1);
      positionSuccess({ coords: { latitude: 25.038923456, longitude: 102.718345678 } });
      const result = await first;
      assert.equal(result.city, '昆明市');
      assert.equal(result.source, 'GEOLOCATION');
      assert.equal(fetchCount, 1);
      assert.equal(request.url, '/api/location/reverse-geocode/save');
      assert.equal(request.options.method, 'POST');
      assert.equal(request.options.headers.Authorization, 'Bearer location-test-token');
      assert.deepEqual(JSON.parse(request.options.body), { latitude: 25.0389235, longitude: 102.7183457 });
    });
  } finally {
    globalThis.fetch = originalFetch;
  }
});

test('maps network and geocoding failures without inventing a fallback city', async () => {
  const originalFetch = globalThis.fetch;
  try {
    for (const [response, expected] of [
      [new Response(JSON.stringify({ success: false, code: 'MAP_NOT_CONFIGURED', message: '地图服务尚未配置' }), { status: 503 }), '地图服务尚未配置'],
      [new Response(JSON.stringify({ success: false, code: 'GEOCODING_UPSTREAM_ERROR', message: '上游错误' }), { status: 502 }), '逆地理编码服务异常'],
      [new Response(JSON.stringify({ success: false, code: 'MAP_UNAVAILABLE', message: '连接失败' }), { status: 503 }), '网络连接失败'],
      [new TypeError('fetch failed'), '网络连接失败']
    ]) {
      const browser = geolocationWith(({ success }) => success({ coords: { latitude: 48.8566, longitude: 2.3522 } }));
      globalThis.fetch = response instanceof Error ? async () => { throw response; } : async () => response;
      await withBrowser({ navigator: { geolocation: browser.geolocation }, window: secureWindow }, async () => {
        await assert.rejects(location.locateCurrentCity(), error =>
          error instanceof location.GeolocationFailure && error.message.includes(expected) && !/北京|杭州/.test(error.message));
      });
    }
    const timeout = new DOMException('request timed out', 'TimeoutError');
    globalThis.fetch = async () => { throw timeout; };
    const browser = geolocationWith(({ success }) => success({ coords: { latitude: 48.8566, longitude: 2.3522 } }));
    await withBrowser({ navigator: { geolocation: browser.geolocation }, window: secureWindow }, async () => {
      await assert.rejects(location.locateCurrentCity(), error =>
        error instanceof location.GeolocationFailure && error.code === 'NETWORK_TIMEOUT' && error.message.includes('请求超时'));
    });
  } finally {
    globalThis.fetch = originalFetch;
  }
});
