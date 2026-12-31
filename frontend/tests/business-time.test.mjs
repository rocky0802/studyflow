import assert from 'node:assert/strict';
import { test } from 'node:test';
import { build } from 'esbuild';

const bundle = await build({ entryPoints: ['src/shared/utils/businessTime.ts'], write: false, format: 'esm' });
const { businessDate, formatBusinessTime, timeZoneLabel } = await import(
  `data:text/javascript;base64,${Buffer.from(bundle.outputFiles[0].contents).toString('base64')}`
);

test('Beijing midnight changes the chat day at 16:00 UTC', () => {
  assert.equal(businessDate('2026-12-31T15:59:59Z'), '2026-12-31');
  assert.equal(formatBusinessTime('2026-12-31T16:00:00Z'), '2027-01-01 00:00:00');
  assert.equal(formatBusinessTime('2027-01-01 00:00:00'), '2027-01-01 00:00:00');
});

test('the default clock displays Beijing and preserves explicit alternative zones', () => {
  assert.equal(timeZoneLabel(), '北京时间（UTC+8）');
  assert.equal(timeZoneLabel('Asia/Shanghai'), timeZoneLabel());
  assert.equal(timeZoneLabel('UTC'), 'UTC');
});

test('task instants are converted exactly once to the saved scheduling zone', () => {
  assert.equal(formatBusinessTime('2026-12-31T04:01:00Z', 'short', 'Asia/Shanghai'), '2026-12-31 12:01');
  assert.equal(formatBusinessTime('2026-12-31T22:01:00Z', 'short', 'Pacific/Honolulu'), '2026-12-31 12:01');
  assert.equal(formatBusinessTime('2026-12-31T04:01:00Z', 'date', 'Pacific/Honolulu'), '2026-12-30');
  assert.equal(formatBusinessTime('2026-12-31T04:01:00Z', 'time', 'invalid/zone'), '时区不可用');
});
