import test from 'node:test';
import assert from 'node:assert/strict';
import { randomInt, randomUUID } from 'node:crypto';
import { setTimeout as delay } from 'node:timers/promises';

const env = process.env;
test('live StudyFlow RAG: retrieve, answer with citation and retire a document', {
  skip: env.STUDYFLOW_RAG_CONFIRM !== 'paid-test-and-cleanup' && 'Requires explicit cost and test cleanup confirmation'
}, async t => {
  const root = new URL(env.STUDYFLOW_RAG_API);
  assert.ok(root.protocol === 'https:' || (root.protocol === 'http:' && ['localhost', '127.0.0.1', '[::1]'].includes(root.hostname)));
  assert.ok(!root.username && !root.password && !root.search && !root.hash && root.pathname.endsWith('/api'));
  const token = env.STUDYFLOW_RAG_TOKEN, embeddingModelId = env.STUDYFLOW_RAG_EMBEDDING, modelConfigId = env.STUDYFLOW_RAG_CHAT;
  assert.ok(token && embeddingModelId && modelConfigId, 'Missing test token or model configuration IDs');
  async function api(path, method = 'GET', data) {
    const raw = typeof data === 'string';
    const response = await fetch(root.href + path, {
      method, redirect: 'error', signal: AbortSignal.timeout(240000),
      headers: {Authorization: `Bearer ${token}`, 'Content-Type': raw ? 'application/octet-stream' : 'application/json'},
      body: raw ? data : JSON.stringify(data)
    });
    assert.ok(response.ok, `${method} ${path} returned ${response.status}`);
    return (await response.json()).data;
  }
  const created = [];
  function remember(prefix, item) {
    assert.match(item.id, /^[0-9a-f-]{36}$/i);
    created.push(prefix + '/' + item.id);
    return item.id;
  }
  t.after(async () => {
    const failed = [];
    for (const prefix of ['/chat/conversations/', '/knowledge-bases/', '/chat/attachments/']) {
      for (const path of created.filter(path => path.startsWith(prefix))) {
        try { await api(path, 'DELETE'); } catch { failed.push(path); }
      }
    }
    assert.deepEqual(failed, [], 'Manual cleanup required for test resources');
  });
  const code = `Z-${randomUUID().slice(0, 8)}`, seconds = randomInt(1000, 9999);
  const base = remember('/knowledge-bases', await api('/knowledge-bases', 'POST', {name: `RAG test ${code}`, embeddingModelId, strategy: 'VECTOR'}));
  const path = `/knowledge-bases/${base}`;
  async function upload(name, text) {
    const attachmentId = remember('/chat/attachments', await api(`/chat/attachments?name=${name}.md`, 'POST', text));
    const doc = await api(`${path}/documents`, 'POST', {attachmentId});
    assert.match(doc.id, /^[0-9a-f-]{36}$/i);
    for (let i = 0; i < 120; i++) {
      const state = await api(`/knowledge-tasks/${doc.id}`);
      if (state.status === 'READY') return doc.id;
      assert.ok(!['FAILED', 'PARSED', 'CANCELLED'].includes(state.status), `Unexpected index status ${state.status}`);
      await delay(1000);
    }
    assert.fail('Indexing timed out');
  }
  const target = await upload('instrument', `# 实验规程\n样品 ${code} 上机前必须预热 ${seconds} 秒。`);
  const other = await upload('library', '# 借阅规则\n阅览室内禁止饮食。');
  const question = `样品 ${code} 需要提前加热多少秒？用阿拉伯数字回答并按 [1] 格式给出来源。`;
  const retrieve = async () => (await api(`${path}/retrieve`, 'POST', {question, topK: 2})).citations;
  const [first] = await retrieve();
  assert.equal(first.documentId, target);assert.ok(first.content.includes(String(seconds)));
  const conversationId = remember('/chat/conversations', await api('/chat/conversations', 'POST', {modelConfigId}));
  const {message} = await api('/chat/completions', 'POST', {conversationId, modelConfigId, content: question,
    skipLearningProfile: true, knowledge: {baseIds: [base], allowGeneral: false}});
  assert.equal(message.status, 'completed');assert.equal(message.citations[0].id, first.id);
  assert.ok(message.content.includes(String(seconds)) && message.content.includes('[1]'), 'Missing answer or source number');
  await api(`/knowledge-documents/${target}`, 'DELETE');
  assert.deepEqual((await retrieve()).map(c => c.documentId), [other]);
});
