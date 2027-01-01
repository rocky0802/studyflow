import assert from 'node:assert/strict';
import { execFileSync, spawnSync } from 'node:child_process';
import { existsSync } from 'node:fs';
import { copyFile, mkdir, mkdtemp, readFile, rm } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { dirname, join, resolve } from 'node:path';
import test from 'node:test';
import { fileURLToPath } from 'node:url';

const root = fileURLToPath(new URL('../', import.meta.url));
const text = path => readFile(join(root, path), 'utf8');
const candidates = [...new Set(execFileSync('git', ['ls-files', '-co', '--exclude-standard', '-z'], { cwd: root })
  .toString().split('\0').filter(path => path && existsSync(join(root, path))))];

test('the only first-party README is at the repository root', () => {
  assert.deepEqual(candidates.filter(path => /(^|\/)readme(?:\.[^/]*)?$/i.test(path)), ['README.md']);
});

test('README local Markdown and HTML links resolve', async () => {
  const readme = await text('README.md');
  const targets = [...readme.matchAll(/\]\(([^\s)]+)\)|(?:src|href)="([^"]+)"/g)]
    .map(match => match[1] || match[2]);
  let checked = 0;
  for (const target of targets) {
    if (/^(?:[a-z]+:|#|\/\/)/i.test(target)) continue;
    const path = decodeURIComponent(target.split(/[?#]/)[0]);
    assert.ok(existsSync(resolve(root, path)), `Missing README target: ${path}`);
    checked++;
  }
  assert.ok(checked >= 5);
});

test('README commands reference existing configuration, scripts and OCR entry points', async () => {
  const readme = await text('README.md');
  const commands = [...readme.matchAll(/```(?:bash|powershell)\r?\n([\s\S]*?)```/g)].map(match => match[1]).join('\n');
  const paths = commands.match(/(?:deploy|scripts|services[\/]ocr-service)[\/]?[\w./\\-]*\.(?:ps1|sh|ya?ml|txt)/g) || [];
  assert.ok(paths.length >= 10);
  for (const path of paths) assert.ok(existsSync(join(root, path.replaceAll('\\', '/'))), `Missing command path: ${path}`);
  assert.match(readme, /py -3\.13/);
  assert.match(readme, /127\.0\.0\.1:8088/);
  assert.match(readme, /127\.0\.0\.1:5173/);
});

test('Compose build contexts and OCR browser working directory use the migrated service', async () => {
  const compose = await text('deploy/compose.yml');
  const contexts = [...compose.matchAll(/^\s+build: (.+)$/gm)].map(match => match[1].trim());
  assert.equal(contexts.length, 3);
  for (const context of contexts) assert.ok(existsSync(resolve(root, 'deploy', context, 'Dockerfile')), `Missing Dockerfile: ${context}`);
  assert.match(compose, /build: \.\.\/services\/ocr-service/);
  assert.match(compose, /network_mode: service:backend/);
  assert.match(await text('frontend/tests/ocr-browser.mjs'), /join\(root, 'services', 'ocr-service'\)/);
  assert.ok(!existsSync(join(root, 'ocr-service')));
});

test('private configuration and generated artifacts stay out of release candidates', () => {
  for (const path of candidates) {
    assert.doesNotMatch(path, /(^|\/)(?:node_modules|target|dist|\.venv|__pycache__|\.idea|\.git)\//, path);
    assert.ok(!/(^|\/)\.env(?:\.|$)/.test(path) || path.endsWith('.env.example'), path);
    assert.doesNotMatch(path, /\.(?:onnx(?:\.data)?|safetensors|pyc|sqlite3?|mv\.db|log|tgz)$/i, path);
  }
});

test('both initializers generate valid independent secrets and refuse to replace keys', async t => {
  const bash = process.env.BASH_BIN || 'bash';
  const implementations = [
    { name: 'PowerShell', script: 'init-deploy.ps1', exe: 'powershell.exe', args: ['-NoProfile', '-ExecutionPolicy', 'Bypass', '-File'], available: process.platform === 'win32' },
    { name: 'Bash', script: 'init-deploy.sh', exe: bash, args: [], available: spawnSync(bash, ['--version'], { windowsHide: true }).status === 0 }
  ];
  for (const implementation of implementations) {
    await t.test(implementation.name, { skip: !implementation.available }, async () => {
      const fixture = await mkdtemp(join(tmpdir(), 'studyflow-init-'));
      try {
        await mkdir(join(fixture, 'scripts'));
        await mkdir(join(fixture, 'deploy'));
        const script = join(fixture, 'scripts', implementation.script);
        await copyFile(join(root, 'scripts', implementation.script), script);
        await copyFile(join(root, 'deploy/.env.example'), join(fixture, 'deploy/.env.example'));
        const run = () => spawnSync(implementation.exe, [...implementation.args, script], { cwd: fixture, encoding: 'utf8', windowsHide: true });
        const first = run();
        assert.equal(first.status, 0, first.stderr);
        const config = await readFile(join(fixture, 'deploy/.env'), 'utf8');
        const values = Object.fromEntries(config.trim().split(/\r?\n/).filter(line => /^[A-Z_]+=/.test(line))
          .map(line => { const i = line.indexOf('='); return [line.slice(0, i), line.slice(i + 1)]; }));
        for (const key of ['MYSQL_ROOT_PASSWORD', 'DB_PASSWORD', 'QDRANT_API_KEY']) assert.match(values[key], /^[a-f0-9]{64}$/);
        for (const key of ['MODEL_ENCRYPTION_KEY', 'MAIL_CREDENTIAL_ENCRYPTION_KEY']) assert.equal(Buffer.from(values[key], 'base64').length, 32);
        assert.equal(new Set(['MYSQL_ROOT_PASSWORD', 'DB_PASSWORD', 'QDRANT_API_KEY', 'MODEL_ENCRYPTION_KEY', 'MAIL_CREDENTIAL_ENCRYPTION_KEY'].map(key => values[key])).size, 5);
        assert.notEqual(run().status, 0);
        assert.equal(await readFile(join(fixture, 'deploy/.env'), 'utf8'), config);
        for (const key of ['DB_PASSWORD', 'MODEL_ENCRYPTION_KEY']) assert.ok(!first.stdout.includes(values[key]));
      } finally {
        assert.equal(dirname(fixture), tmpdir());
        await rm(fixture, { recursive: true, force: true });
      }
    });
  }
});
