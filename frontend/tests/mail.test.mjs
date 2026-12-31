import assert from 'node:assert/strict';
import { test } from 'node:test';
import { build } from 'esbuild';

const bundle = await build({
  stdin: { contents: `export { useMail } from './src/modules/mail/composables/useMail';
    export { mailApi } from './src/modules/mail/api/mail.api';`, resolveDir: process.cwd() },
  bundle: true, write: false, format: 'esm', alias: { '@': `${process.cwd()}/src` },
  define: { 'import.meta.env': '{}' }
});
const { useMail, mailApi } = await import(`data:text/javascript;base64,${Buffer.from(bundle.outputFiles[0].contents).toString('base64')}`);

function sentMailbox(t) {
  const mail = useMail();
  mail.selectedAccountId.value = '10';
  mail.folder.value = 'sent';
  mail.messages.value = [{ id: '11' }];
  t.mock.method(mailApi, 'listAccounts', async () => [{ id: '10' }]);
  return mail;
}

test('sent refresh syncs the selected account before listing sent messages', async t => {
  const mail = sentMailbox(t);
  const calls = [];
  t.mock.method(mailApi, 'syncAccount', async id => calls.push(['sync', id]));
  t.mock.method(mailApi, 'listSent', async ({ accountId, page }) => {
    calls.push(['sent', accountId, page]);
    return { items: [{ id: '12' }, { id: '11' }], page, total: 2, hasNext: false };
  });
  await mail.refresh();
  assert.deepEqual(calls, [['sync', '10'], ['sent', '10', 1]]);
  assert.deepEqual(mail.messages.value.map(row => row.id), ['12', '11']);
});

test('failed sync keeps local sent messages visible', async t => {
  const mail = sentMailbox(t);
  t.mock.method(mailApi, 'syncAccount', async () => { throw new Error('offline'); });
  await mail.refresh();
  assert.equal(mail.listError.value, 'offline');
  assert.equal(mail.messages.value[0].id, '11');
  assert.equal(mail.syncing.value, false);
});

test('a late sync cannot reset another folder and flagged refresh stays local', async t => {
  const mail = sentMailbox(t);
  let finish;
  const sync = t.mock.method(mailApi, 'syncAccount', () => new Promise(resolve => { finish = resolve; }));
  const list = t.mock.method(mailApi, 'listMessages', async () => ({ items: [], page: 1, total: 0, hasNext: false }));
  const pending = mail.refresh();
  await mail.selectFolder('flagged');
  finish();
  await pending;
  assert.equal(list.mock.callCount(), 1);
  await mail.refresh();
  assert.equal(sync.mock.callCount(), 1);
  assert.equal(list.mock.callCount(), 2);
});
