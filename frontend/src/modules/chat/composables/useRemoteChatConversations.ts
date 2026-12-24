import { computed, onMounted, onUnmounted, ref, watch } from 'vue';
import { chatApi, streamChat, type ServerConversation, type ServerMessage } from '../api/chat.api';
import type { Conversation, ChatMessage } from './useChatConversations';

export function useRemoteChatConversations() {
  const conversations = ref<Conversation[]>([]);
  const currentId = ref('');
  const messagesByConversation = ref<Record<string, ChatMessage[]>>({});
  const drafts = ref<Record<string, string>>({});
  const search = ref('');
  const error = ref('');
  const loading = ref(false);
  const pendingIds = ref(new Set<string>());
  const controllers = new Map<string, { controller: AbortController; taskId?: string; stopRequested?: boolean }>();
  const token = localStorage.getItem('token') || '';
  let disposed = false, sequence = 0;
  let initialization: Promise<void> = Promise.resolve();
  let polling: ReturnType<typeof setInterval> | undefined;
  let searchTimer: ReturnType<typeof setTimeout> | undefined;
  const draft = computed({ get: () => drafts.value[currentId.value] || '', set: v => { drafts.value[currentId.value] = v; } });
  const current = computed(() => conversations.value.find(c => c.id === currentId.value));
  const messages = computed(() => messagesByConversation.value[currentId.value] || []);
  const isSending = computed(() => pendingIds.value.has(currentId.value) || Boolean(current.value?.activeJobId));
  const groups = computed(() => [{ label: '置顶', items: conversations.value.filter(c => c.pinned) }, ...['今天', '昨天', '最近七天', '更早'].map(group => ({ label: group, items: conversations.value.filter(c => !c.pinned && c.group === group) }))].filter(g => g.items.length));
  function convert(c: ServerConversation): Conversation {
    const start = new Date(); start.setHours(0, 0, 0, 0);
    const day = Math.floor((start.getTime() - Date.parse(c.updatedAt)) / 86400000);
    return { ...c, group: day < 0 ? '今天' : day < 1 ? '昨天' : day < 6 ? '最近七天' : '更早' };
  }
  function message(m: ServerMessage): ChatMessage { return { id: m.id, role: m.role === 'user' ? 'user' : 'assistant', text: m.content, model: m.modelName, status: m.status, reasoning: m.reasoningContent, error: m.errorMessage }; }
  async function perform(action: () => Promise<void>) { try { error.value = ''; await action(); } catch (cause) { if (!disposed) error.value = cause instanceof Error ? cause.message : '聊天操作失败，请重试'; } }
  async function reload() {
    const version = ++sequence; loading.value = true;
    try {
      const rows: ServerConversation[] = [];
      for (let page = 1; page <= 100; page++) { const result = await chatApi.conversations(search.value, page); rows.push(...result.items); if (rows.length >= result.total || !result.items.length) break; }
      if (disposed || version !== sequence) return;
      conversations.value = rows.map(convert);
      if (!currentId.value && rows[0]) currentId.value = rows[0].id;
    } finally { if (version === sequence && !disposed) loading.value = false; }
  }
  async function loadMessages(id: string) {
    if (!id || pendingIds.value.has(id)) return;
    const rows: ServerMessage[] = [];
    for (let page = 1; page <= 100; page++) { const result = await chatApi.messages(id, page); rows.unshift(...result.items); if (rows.length >= result.total || !result.items.length) break; }
    if (!disposed && !pendingIds.value.has(id)) messagesByConversation.value[id] = rows.filter(m => m.role === 'user' || m.role === 'assistant').map(message);
  }
  function createConversation() { return perform(async () => { const c = await chatApi.create(); if (disposed) return; conversations.value.unshift(convert(c)); currentId.value = c.id; }); }
  async function selectConversation(id: string) { if (!id || disposed) return false; if (!conversations.value.some(item => item.id === id)) { await reload(); if (!conversations.value.some(item => item.id === id)) return false; } currentId.value = id; await loadMessages(id); return true; }
  function deleteConversation(id: string) { return perform(async () => { if (pendingIds.value.has(id)) throw new Error('请先停止该会话的生成'); await chatApi.remove(id); conversations.value = conversations.value.filter(c => c.id !== id); delete messagesByConversation.value[id]; delete drafts.value[id]; if (currentId.value === id) currentId.value = conversations.value[0]?.id || ''; }); }
  function renameConversation(id: string, title: string) { return perform(async () => { await chatApi.update(id, { title }); await reload(); }); }
  function togglePin(id: string) { return perform(async () => { const c = conversations.value.find(c => c.id === id); if (c) { await chatApi.update(id, { pinned: !c.pinned }); await reload(); } }); }
  function saveConversationModel(modelConfigId: string) { const id = currentId.value; if (id && modelConfigId && !isSending.value) void perform(async () => { const c = await chatApi.update(id, { modelConfigId }); const old = conversations.value.find(v => v.id === id); if (old) old.modelConfigId = c.modelConfigId; }); }

  async function generate(id: string, modelConfigId: string | undefined, text: string, path: string, body: unknown) {
    if (pendingIds.value.has(id)) return;
    const entry = { controller: new AbortController(), taskId: undefined as string | undefined, stopRequested: false };
    controllers.set(id, entry); pendingIds.value.add(id); error.value = '';
    const list = messagesByConversation.value[id] ||= [];
    if (path === '/stream') list.push({ id: `pending-user-${crypto.randomUUID()}`, role: 'user', text });
    const reply: ChatMessage = { id: `pending-assistant-${crypto.randomUUID()}`, role: 'assistant', text: '', status: 'generating' };
    list.push(reply);
    try {
      await streamChat(path, body, token, entry.controller.signal, (name, event) => {
        if (disposed) return;
        if (name === 'start') { entry.taskId = event.taskId; reply.id = event.messageId || reply.id; if (entry.stopRequested && entry.taskId) void chatApi.stop(entry.taskId, token).catch(() => {}); }
        else if (name === 'delta') reply.text += event.content || '';
        else if (name === 'reasoning') reply.reasoning = (reply.reasoning || '') + (event.content || '');
        else if (['done', 'stopped', 'error'].includes(name)) { reply.status = name === 'done' ? 'completed' : name === 'stopped' ? 'stopped' : 'failed'; if (name === 'error') error.value = event.message || '生成失败，已保留部分回复'; }
        // Mutate through the reactive array to update Markdown as text arrives.
        messagesByConversation.value[id] = [...list];
      });
    } catch (cause) { if (!disposed && !entry.stopRequested) error.value = cause instanceof Error ? cause.message : '生成失败，请重试'; }
    finally {
      controllers.delete(id); pendingIds.value.delete(id);
      if (!disposed) { try { await loadMessages(id); await reload(); } catch (cause) { error.value ||= cause instanceof Error ? cause.message : '历史同步失败'; } }
    }
  }
  async function sendDemo(modelConfigId?: string) {
    const text = draft.value.trim(); if (!text || isSending.value) return;
    if (!modelConfigId) { error.value = '请先配置并选择已启用的聊天模型'; return; }
    if (!currentId.value) await createConversation();
    const id = currentId.value; if (!id) return;
    draft.value = ''; await generate(id, modelConfigId, text, '/stream', { conversationId: id, modelConfigId, content: text });
  }
  async function stopGeneration(id = currentId.value) {
    const entry = controllers.get(id); if (!entry) { const taskId = conversations.value.find(c => c.id === id)?.activeJobId; if (taskId) await perform(async () => { await chatApi.stop(taskId, token); }); return; }
    entry.stopRequested = true;
    if (entry.taskId) await perform(async () => { await chatApi.stop(entry.taskId!, token); });
  }
  function regenerate(modelConfigId?: string) { return generate(currentId.value, modelConfigId, '', '/regenerate', { conversationId: currentId.value, modelConfigId }); }
  function editMessage(id: string | number, content: string, modelConfigId?: string) { return generate(currentId.value, modelConfigId, '', `/messages/${id}/edit`, { content, modelConfigId }); }
  watch(currentId, id => { void perform(() => loadMessages(id)); });
  watch(search, () => { clearTimeout(searchTimer); searchTimer = setTimeout(() => { void perform(reload); }, 300); });
  onMounted(() => { initialization = perform(async () => { await reload(); if (!currentId.value) await createConversation(); }); polling = setInterval(() => { if (!disposed && current.value?.activeJobId && !controllers.has(currentId.value)) void perform(async () => { await reload(); await loadMessages(currentId.value); }); }, 2500); });
  onUnmounted(() => {
    disposed = true; sequence++; clearTimeout(searchTimer); clearInterval(polling);
    controllers.forEach(entry => { if (entry.taskId) void chatApi.stop(entry.taskId, token).catch(() => {}); entry.controller.abort(); });
  });
  return { conversations, currentId, current, messages, draft, search, groups, isSending, error, loading, demoMode: false, ready: () => initialization, reload: () => perform(reload), selectConversation, createConversation, deleteConversation, renameConversation, togglePin, saveConversationModel, sendDemo, stopGeneration, regenerate, editMessage };
}
