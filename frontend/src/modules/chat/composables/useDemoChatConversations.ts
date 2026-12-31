import { computed, onUnmounted, ref } from 'vue';

export type Conversation = { id: string; title: string; group: '今天' | '昨天' | '最近七天' | '更早'; pinned?: boolean; modelConfigId?: string; activeJobId?: string };
export type ChatMessage = import('@/modules/knowledge/types/knowledge.types').KnowledgeMessage & import('../api/chat.api').ReasoningInfo & { id: number | string; role: 'user' | 'assistant'; text: string; model?: string; status?: string; reasoning?: string; error?: string; learningProfileApplied?: boolean; memoryNotice?:string; imageTaskId?: string; messageType?: 'TEXT'|'IMAGE'|'FILE'|'ERROR'; attachments?:import('../api/attachments.api').Attachment[]; phase?:string; agentSequence?:number; webSources?:import('../api/chat.api').WebSource[]; webSearchNotice?:string; searchResultCount?:number };

// Local demo adapter. Keep UI independent of persistence and future streaming API.
export function useDemoChatConversations() {
  const conversations = ref<Conversation[]>([
    { id: 'today-1', title: '数据结构第三章复习', group: '今天', pinned: true },
    { id: 'today-2', title: '概率论课堂笔记整理', group: '今天' },
    { id: 'yesterday-1', title: '算法复杂度分析', group: '昨天' },
    { id: 'week-1', title: '英语阅读练习计划', group: '最近七天' },
    { id: 'week-2', title: '软件工程复习提纲', group: '最近七天' }
  ]);
  const currentId = ref('today-1');
  const messagesByConversation = ref<Record<string, ChatMessage[]>>({
    'yesterday-1': [
      { id: 1, role: 'user', text: '帮我分析一下时间复杂度和空间复杂度的区别。' },
      { id: 2, role: 'assistant', text: '时间复杂度描述算法运行时间随输入规模增长的变化，空间复杂度描述额外内存占用的变化。可以把它们分别理解为“运行得多快”和“需要多少额外空间”。', model: 'DeepSeek Chat' }
    ]
  });
  const drafts = ref<Record<string, string>>({});
  const draft = computed({ get: () => drafts.value[currentId.value] || '', set: value => { drafts.value[currentId.value] = value; } });
  const search = ref('');
  const pendingIds = ref<Set<string>>(new Set());
  const timers = new Map<string, number>();
  const current = computed(() => conversations.value.find(item => item.id === currentId.value));
  const messages = computed(() => messagesByConversation.value[currentId.value] || []);
  const isSending = computed(() => pendingIds.value.has(currentId.value));
  const groups = computed(() => {
    const filtered = conversations.value.filter(item => item.title.toLowerCase().includes(search.value.trim().toLowerCase()));
    return [
      { label: '置顶', items: filtered.filter(item => item.pinned) },
      ...['今天', '昨天', '最近七天'].map(group => ({ label: group, items: filtered.filter(item => !item.pinned && item.group === group) }))
    ].filter(group => group.items.length);
  });

  function createConversation() {
    const id = `conversation-${crypto.randomUUID()}`;
    conversations.value.unshift({ id, title: '新对话', group: '今天' });
    currentId.value = id;
  }
  function selectConversation(id: string) { if (!conversations.value.some(item => item.id === id)) return false; currentId.value = id; return true; }
  const ready = () => Promise.resolve();
  function stopGeneration(id = currentId.value) {
    window.clearTimeout(timers.get(id));
    timers.delete(id);
    pendingIds.value.delete(id);
  }
  function deleteConversation(id: string) {
    stopGeneration(id);
    const index = conversations.value.findIndex(item => item.id === id);
    conversations.value = conversations.value.filter(item => item.id !== id);
    delete messagesByConversation.value[id];
    delete drafts.value[id];
    if (currentId.value === id) {
      const next = conversations.value[Math.max(0, index - 1)];
      if (next) currentId.value = next.id;
      else createConversation();
    }
  }
  function renameConversation(id: string, title: string) {
    const item = conversations.value.find(item => item.id === id);
    if (item && title.trim()) item.title = title.trim();
  }
  function togglePin(id: string) {
    const item = conversations.value.find(item => item.id === id);
    if (item) item.pinned = !item.pinned;
  }
  function sendDemo(modelName?: string) {
    const text = draft.value.trim();
    if (!text || isSending.value) return;
    const id = currentId.value;
    messagesByConversation.value[id] ||= [];
    const list = messagesByConversation.value[id];
    list.push({ id: Date.now(), role: 'user', text });
    if (current.value?.title === '新对话') current.value.title = text.slice(0, 48);
    draft.value = '';
    pendingIds.value.add(id);
    timers.set(id, window.setTimeout(() => {
      list.push({ id: Date.now() + 1, role: 'assistant', text: '这是 StudyFlow 的演示回复。真实对话接口接入后，将在这里显示模型回答。你可以先在模型服务中配置供应商与模型。', model: modelName || '未选择模型' });
      stopGeneration(id);
    }, 650));
  }
  onUnmounted(() => { timers.forEach(timer => window.clearTimeout(timer)); });
  return { reading:ref(false),hasEarlier:ref(false),loadEarlier:async()=>{},acceptImage:async()=>{},error: ref(''),listError:ref(''),messageError:ref(''), loading: ref(false), demoMode: true, ready, reload: () => {}, selectConversation, saveConversationModel: (_id: string) => {}, regenerate: (_id?: string) => {}, editMessage: (_id: string | number, _content: string, _model?: string) => {}, conversations, currentId, current, messages, draft, search, groups, isSending, createConversation, deleteConversation, renameConversation, togglePin, sendDemo, stopGeneration };
}
