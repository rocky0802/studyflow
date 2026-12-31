import assert from 'node:assert/strict';
import { test } from 'node:test';
import { readFile } from 'node:fs/promises';
import { build } from 'esbuild';
import { JSDOM } from 'jsdom';

const dom = new JSDOM('<!doctype html><html><body></body></html>');
globalThis.window = dom.window;
globalThis.document = dom.window.document;
const dompurifyPath = new URL('../node_modules/dompurify/dist/purify.es.mjs', import.meta.url).href;
const output = await build({
  stdin: {
    contents: `export { renderMarkdown } from './src/shared/utils/renderMarkdown.ts';
      export { normalizeImportedSettings, defaultSettings } from './src/modules/settings/stores/settings.store.ts';
      export { deviceSettings, parseDeviceSettings } from './src/modules/settings/utils/deviceSettings.ts';`,
    resolveDir: process.cwd()
  },
  bundle: true, platform: 'node', format: 'esm', write: false,
  alias: { '@': `${process.cwd()}/src`, dompurify: dompurifyPath }, external: [dompurifyPath],
  define: { 'import.meta.env': JSON.stringify({ VITE_API_BASE_URL: '/api' }) }
});
const api = await import(`data:text/javascript;base64,${Buffer.from(output.outputFiles[0].text).toString('base64')}`);

test('Markdown produces headings, lists, tables and code without unsafe HTML', () => {
  const source = '# H1\n\n## H2\n\n### H3\n\n#### H4\n\n正文 **重点** `inline`\n\n- 第一项\n- 第二项\n\n> 引用\n\n| A | B |\n| --- | --- |\n| 1 | 2 |\n\n```ts\nconst value = 1 < 2;\n```\n\n<img src="https://example.test/track" onerror="alert(1)">\n\n[bad](javascript:alert(1))';
  document.body.innerHTML = api.renderMarkdown(source);
  for (const selector of ['h1','h2','h3','h4','strong','code','ul li','blockquote','.markdown-table table','pre code']) assert.ok(document.querySelector(selector), selector);
  assert.equal(document.querySelectorAll('img,script,[onerror],iframe,style').length, 0);
  assert.equal(document.querySelector('a').hasAttribute('href'), false);
  assert.equal(document.querySelector('pre code').textContent.trim(), 'const value = 1 < 2;');
  assert.equal(document.querySelector('.markdown-table').getAttribute('tabindex'), '0');
});

test('math preference preserves code, invalid formulas and the Markdown trust boundary', () => {
  const source = '行内 $x_1 + y_2$\n\n$$\n\\frac{1}{2}\n$$\n\n`$code$`\n\n```\n$x$\n```\n\n$\\invalid{$';
  assert.doesNotMatch(api.renderMarkdown(source, [], false), /class="katex/);
  document.body.innerHTML = api.renderMarkdown(source, [], true);
  assert.equal(document.querySelectorAll('.katex').length, 2);
  assert.ok(document.querySelector('.katex-display .mfrac'));
  assert.deepEqual([...document.querySelectorAll('code')].map(el => el.textContent.trim()), ['$code$', '$x$']);
  assert.match(document.body.textContent, /\$\\invalid\{\$/);
  document.body.innerHTML = api.renderMarkdown('$\\href{javascript:alert(1)}{link}$ <img src="bad">', [], true);
  assert.equal(document.querySelector('a, img, script'), null);
});

test('font defaults, legacy migration and independent reading preference', () => {
  assert.equal(api.defaultSettings.appearance.fontSize, 14);
  assert.equal(api.defaultSettings.appearance.chatFontSize, 16);
  const legacy = api.normalizeImportedSettings({ appearance: { fontSize: 26, chatFontSize: 26, theme: 'dark' } });
  assert.equal(legacy.appearance.fontSize, 14);
  assert.equal(legacy.appearance.chatFontSize, 16);
  assert.equal(legacy.appearance.theme, 'dark');
  const supportedLegacy = api.normalizeImportedSettings({ appearance: { fontSize: 20, chatFontSize: 18 } });
  assert.equal(supportedLegacy.appearance.fontSize, 20);
  assert.equal(supportedLegacy.appearance.chatFontSize, 18);
  const current = api.normalizeImportedSettings({ appearance: { typographyVersion: 1, fontSize: 14, chatFontSize: 20 } });
  assert.equal(current.appearance.fontSize, 14);
  assert.equal(current.appearance.chatFontSize, 20);
  const invalid = api.normalizeImportedSettings({ appearance: { typographyVersion: 1, fontSize: NaN, chatFontSize: Infinity } });
  assert.equal(invalid.appearance.fontSize, 14);
  assert.equal(invalid.appearance.chatFontSize, 16);
});

test('the minimum UI size survives storage normalization and device export/import', () => {
  const settings = api.normalizeImportedSettings({ appearance: { typographyVersion: 1, fontSize: 12, chatFontSize: 20 } });
  assert.equal(settings.appearance.fontSize, 12);
  const exported = api.deviceSettings(settings);
  assert.equal(api.parseDeviceSettings(exported).appearance.fontSize, 12);
  assert.equal(api.parseDeviceSettings(exported).appearance.chatFontSize, 20);
  assert.throws(() => api.parseDeviceSettings({ ...exported, appearance: { ...exported.appearance, fontSize: 11 } }));
});

test('shared text palettes exceed 4.5:1 on the actual light and dark surfaces', () => {
  function luminance(hex) {
    const values = hex.match(/[\da-f]{2}/gi).map(value => parseInt(value,16)/255).map(value => value <= .04045 ? value/12.92 : ((value+.055)/1.055)**2.4);
    return values[0]*.2126+values[1]*.7152+values[2]*.0722;
  }
  for (const [texts, backgrounds] of [
    [['1e293b','475569','64748b','4f46e5'],['ffffff','f8f9fb','f8f9fc']],
    [['f1f5f9','cbd5e1','94a3b8','a5b4fc'],['121827','1b2437','202a3c','202c42']]
  ]) for (const text of texts) for (const background of backgrounds) {
    const [bright,dark] = [luminance(text),luminance(background)].sort((a,b)=>b-a);
    assert.ok((bright+.05)/(dark+.05)>=4.5, `#${text} on #${background}`);
  }
});

test('font stylesheet is self hosted and every face supports swap', async () => {
  const css = await readFile(new URL('../src/shared/styles/fonts.css', import.meta.url), 'utf8');
  const faces = css.match(/@font-face\s*\{[^}]*\}/g);
  assert.ok(faces.length > 2);
  for (const face of faces) { assert.match(face,/font-display:\s*swap/); assert.match(face,/unicode-range:/); assert.match(face,/font-weight:\s*100 900/); }
  assert.doesNotMatch(css,/https?:\/\//);
  const globals = await readFile(new URL('../src/shared/styles/global.css', import.meta.url), 'utf8');
  assert.match(globals,/--font-size-base: 1rem/);
  assert.match(globals,/--font-family-mono:/);
});
