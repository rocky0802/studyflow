import { computed, onMounted, onUnmounted, reactive, ref, watch } from 'vue';
import { chatApi, streamChat, type ServerConversation, type ServerMessage } from '../api/chat.api';
import type { Conversation, ChatMessage } from './useChatConversations';
import type { ChatOptions } from '../api/chat.api';
import { generationIndex } from '../stores/generations';
import { businessDate, parseBusinessTime } from '@/shared/utils/businessTime';

export function useRemoteChatConversations() {
  const conversations = ref<Conversation[]>([]);
  const currentId = ref('');
  const messagesByConversation = ref<Record<string, ChatMessage[]>>({});
  const drafts = ref<Record<string, string>>({});
  const search = ref('');
  const error = ref('');
  const listError = ref('');
  const messageError = ref('');
  const loading = ref(false);
  const pendingIds = ref(new Set<string>());
  const history = reactive(new Map<string,{ page:number; more:boolean }>());
  const reads = reactive(new Set<string>());
  const revisions = new Map<string,number>();
  const hasEarlier = computed(() => !!history.get(currentId.value)?.more);
  const reading = computed(() => reads.has(currentId.value));
  const controllers = new Map<string, { controller: AbortController; taskId?: string; stopRequested?: boolean }>();
  const token = localStorage.getItem('token') || '';
  const jobs=generationIndex(token);
  let disposed = false, sequence = 0, navigation = 0;
  let initialization: Promise<void> = Promise.resolve();
  let polling: ReturnType<typeof setInterval> | undefined;
  let searchTimer: ReturnType<typeof setTimeout> | undefined;
  const draft = computed({ get: () => drafts.value[currentId.value] || '', set: v => { drafts.value[currentId.value] = v; } });
  const current = computed(() => conversations.value.find(c => c.id === currentId.value));
  const messages = computed(() => messagesByConversation.value[currentId.value] || []);
  const isSending = computed(() => pendingIds.value.has(currentId.value) || jobs.has(currentId.value));
  const groups = computed(() => [{ label: '置顶', items: conversations.value.filter(c => c.pinned) }, ...['今天', '昨天', '最近七天', '更早'].map(group => ({ label: group, items: conversations.value.filter(c => !c.pinned && c.group === group) }))].filter(g => g.items.length));
  function convert(c: ServerConversation): Conversation {
    const start = parseBusinessTime(businessDate());
    const day = Math.ceil((start.getTime() - parseBusinessTime(c.updatedAt).getTime()) / 86400000);
    return { ...c, group: day <= 0 ? '今天' : day === 1 ? '昨天' : day <= 6 ? '最近七天' : '更早' };
  }
  function message(m: ServerMessage): ChatMessage {
    const text=m.content ?? '';
    const empty=m.role==='assistant' && !m.imageTaskId && (!m.messageType || m.messageType==='TEXT')
      && (m.status==='completed' || m.status==='failed') && !text.trim();
    return { id: m.id, role: m.role === 'user' ? 'user' : 'assistant', text, model: m.modelName,
      status: empty ? 'failed' : m.status, reasoning: m.reasoningContent,
      reasoningEffort: m.reasoningEffort, reasoningTokens: m.reasoningTokens,
      requestModelId:m.requestModelId,requestProtocol:m.requestProtocol,reasoningParameters:m.reasoningParameters,firstTextMs:m.firstTextMs,elapsedMs:m.elapsedMs,
      promptTokens: m.promptTokens, completionTokens: m.completionTokens, totalTokens: m.totalTokens,
      error: m.errorMessage || (empty ? '模型未返回正文，请降低思考强度或重新生成。' : undefined),
      imageTaskId:m.imageTaskId, messageType:m.messageType,attachments:m.attachments,knowledge:m.knowledge,citations:m.citations };
  }
  async function perform(action: () => Promise<void>) { try { error.value = ''; await action(); } catch (cause) { if (!disposed) error.value = cause instanceof Error ? cause.message : '聊天操作失败，请重试'; } }
  async function reload() {
    const version = ++sequence; loading.value = true; listError.value = '';
    try {
      const rows: ServerConversation[] = [];
      for (let page = 1; page <= 100; page++) { const result = await chatApi.conversations(search.value, page); rows.push(...result.items); if (rows.length >= result.total || !result.items.length) break; }
      if (disposed || version !== sequence) return;
      for(const row of rows){
        const job=controllers.get(row.id)?.taskId || row.activeJobId;
        if(job)jobs.set(row.id,job);else jobs.delete(row.id);
        row.activeJobId=job;
      }
      if(!search.value)for(const id of jobs.keys())if(!controllers.has(id)&&!rows.some(r=>r.id===id))jobs.delete(id);
      conversations.value = rows.map(convert);
    } catch(cause) {
      if(version===sequence&&!disposed)listError.value=cause instanceof Error?cause.message:'历史会话加载失败';
      throw cause;
    } finally { if (version === sequence && !disposed) loading.value = false; }
  }
  async function loadMessages(id: string, mode:'open'|'earlier'|'refresh'='open') {
    if (!id || pendingIds.value.has(id)) return;
    const version=(revisions.get(id) || 0)+1;
    revisions.set(id,version); reads.add(id); messageError.value = '';
    try {
      const earlier=mode==='earlier';
      const pages=history.get(id)?.page || 1;
      let page=earlier ? pages+1 : 1;
      let result=await chatApi.messages(id,page);
      const loaded=[...result.items];
      // Keep expanded history when a stream finishes; never fetch all pages on open.
      while(mode==='refresh' && page<pages && loaded.length<result.total && result.items.length) {
        if(disposed || revisions.get(id)!==version || pendingIds.value.has(id)) return;
        result=await chatApi.messages(id,++page);
        loaded.unshift(...result.items);
      }
      if(disposed || revisions.get(id)!==version || pendingIds.value.has(id)) return;
      const previous=messagesByConversation.value[id] || [];
      const applied=new Set(previous.filter(m=>m.learningProfileApplied).map(m=>m.id));
      const notices=new Map(previous.map(m=>[m.id,m.memoryNotice]));
      const rows=loaded.filter(m=>m.role==='user'||m.role==='assistant')
        .map(m=>({...message(m),webSources:m.webSources,webSearchNotice:m.webSearchNotice,learningProfileApplied:applied.has(m.id),memoryNotice:notices.get(m.id)}));
      const seen=new Set(previous.map(m=>m.id));
      messagesByConversation.value[id]=earlier ? [...rows.filter(m=>!seen.has(m.id)),...previous] : rows;
      history.set(id,{page,more:result.items.length>0 && page*(result.pageSize || 100)<result.total});
      messageError.value = '';
    } catch(cause) {
      if(currentId.value===id && revisions.get(id)===version && !disposed) messageError.value=cause instanceof Error?cause.message:'读取对话失败';
    } finally { if(revisions.get(id)===version) reads.delete(id); }
  }
  function createConversation() { navigation++; currentId.value=''; error.value=''; }
  async function selectConversation(id: string) {
    if (!id || disposed) return false;
    const version=++navigation;
    if (!conversations.value.some(item=>item.id===id)) {
      await perform(reload);
      if(disposed || version!==navigation || !conversations.value.some(item=>item.id===id)) return false;
    }
    currentId.value=id; error.value='';
    await loadMessages(id); return true;
  }
  function deleteConversation(id: string) { return perform(async () => {
    if (pendingIds.value.has(id)) throw new Error('请先停止该会话的生成');
    await chatApi.remove(id); conversations.value = conversations.value.filter(c => c.id !== id);
    revisions.delete(id); reads.delete(id); history.delete(id); delete messagesByConversation.value[id]; delete drafts.value[id];
    if (currentId.value === id) { currentId.value = conversations.value[0]?.id || ''; await loadMessages(currentId.value); }
  }); }
  function renameConversation(id: string, title: string) { return perform(async () => { await chatApi.update(id, { title }); await reload(); }); }
  function togglePin(id: string) { return perform(async () => { const c = conversations.value.find(c => c.id === id); if (c) { await chatApi.update(id, { pinned: !c.pinned }); await reload(); } }); }
  function saveConversationModel(modelConfigId: string) { const id = currentId.value; if (id && modelConfigId && !isSending.value) void perform(async () => { const c = await chatApi.update(id, { modelConfigId }); const old = conversations.value.find(v => v.id === id); if (old) old.modelConfigId = c.modelConfigId; }); }

  function acceptDraft(origin:string,id:string,text:string,modelConfigId?:string) {
    if(drafts.value[origin]?.trim()===text.trim()) drafts.value[origin]='';
    if(origin || !id) return;
    drafts.value[id]=drafts.value[origin] || ''; delete drafts.value[origin];
    if(!conversations.value.some(c=>c.id===id)) conversations.value.unshift({id,title:'新对话',modelConfigId,group:'今天'});
    if(currentId.value===origin) currentId.value=id;
  }
  async function acceptImage(origin:string,id:string,text:string) {
    if(disposed) return;
    acceptDraft(origin,id,text);
    await Promise.all([loadMessages(id,'refresh'),perform(reload)]);
  }
  async function generate(id: string, modelConfigId: string | undefined, text: string, path: string, body: unknown,onAccepted?:(id:string)=>void,modelName?:string) {
    if (pendingIds.value.has(id)) return;
    const entry = { controller: new AbortController(), taskId: undefined as string | undefined, stopRequested: false };
    controllers.set(id, entry); pendingIds.value.add(id); error.value = '';
    messagesByConversation.value[id] ||= [];
    const list = messagesByConversation.value[id];
    const key=crypto.randomUUID?.() || `${id}-${Date.now()}`;
    const question:ChatMessage=reactive({id:`pending-user-${key}`,role:'user',text});
    if (path === '/stream') list.push(question);
    const reply: ChatMessage = reactive({ id: `pending-assistant-${key}`, role: 'assistant', text: '', status: 'generating',model:modelName });
    list.push(reply);
    try {
      await streamChat(path, body, token, entry.controller.signal, (name, event) => {
        if (disposed) return;
        if (name === 'start') {
          if(!id) {
            if(!event.conversationId) throw new Error('未收到会话编号，请检查历史记录');
            controllers.delete(id); pendingIds.value.delete(id); delete messagesByConversation.value[id];
            id=event.conversationId;
            controllers.set(id,entry); pendingIds.value.add(id); messagesByConversation.value[id]=list;
          } else if(event.conversationId && event.conversationId!==id) throw new Error('会话编号不匹配');
          question.id=event.userMessageId || question.id;
          question.attachments=event.attachments;
          onAccepted?.(id);
          entry.taskId = event.taskId;
          if(entry.taskId){
            jobs.set(id,entry.taskId);
            const row=conversations.value.find(c=>c.id===id);if(row)row.activeJobId=entry.taskId;
          }
          reply.id = event.messageId || reply.id;
          if(event.modelName)reply.model=event.modelName;
          reply.reasoningEffort = event.reasoningEffort;
          reply.learningProfileApplied = event.learningProfileApplied === true;
          reply.memoryNotice = event.memoryNotice;
          reply.knowledge=event.knowledge;reply.citations=event.citations;
          if (entry.stopRequested && entry.taskId) void chatApi.stop(entry.taskId, token).catch(() => {});
        }
        else if(name==='usage') {
          for(const key of ['promptTokens','completionTokens','totalTokens','reasoningTokens'] as const) {
            if(event[key]!=null)reply[key]=event[key];
          }
        }
        else if(name.startsWith('tool_') || name.startsWith('agent_')) {
          if(event.taskId!==entry.taskId || event.messageId!==reply.id || !event.sequence || event.sequence<=(reply.agentSequence||0))return;
          reply.agentSequence=event.sequence;
          reply.phase=name==='tool_confirmation_required'?'confirming':name.startsWith('tool_')?'executing':'planning';
        }
        else if(name==='phase')reply.phase=event.phase;
        else if(name==='sources')reply.webSources=event.webSources;
        else if(name==='search_results')reply.searchResultCount=event.resultCount;
        else if(name==='search_completed')reply.searchResultCount=event.resultCount;
        else if(name==='search_degraded')reply.webSearchNotice=event.message || '联网搜索不可用，本轮回答未使用网络资料。';
        else if(name==='search_failed')reply.error=event.message || '联网搜索失败';
        else if (name === 'delta') {reply.phase='generating';reply.text += event.content || '';}
        else if (name === 'reasoning') {reply.phase='thinking';reply.reasoning = (reply.reasoning || '') + (event.content || '');}
        else if (['done', 'stopped', 'error'].includes(name)) {
          reply.status = name === 'done' ? 'completed' : name === 'stopped' ? 'stopped' : 'failed';
          if (name === 'error') {
            reply.error = event.message || (reply.text.trim() ? '生成失败，已保留部分回复' : '生成失败，请重新生成');
            if(event.traceId)reply.error+=` (Trace ID: ${event.traceId})`;
            if (currentId.value===id) error.value = reply.error;
          }
        }
      });
    } catch (cause) { if (!disposed && !entry.stopRequested && currentId.value===id) error.value = entry.taskId?'连接中断，正在同步后台任务…':cause instanceof Error ? cause.message : '生成失败，请重试'; }
    finally {
      controllers.delete(id); pendingIds.value.delete(id);
      if(!id) delete messagesByConversation.value[id];
      if (!disposed) { try {
        await reload();await loadMessages(id,'refresh');
        if(!jobs.has(id)&&error.value==='连接中断，正在同步后台任务…')error.value='';
      } catch (cause) { if(currentId.value===id) error.value ||= cause instanceof Error ? cause.message : '历史同步失败'; } }
    }
  }
  async function sendDemo(modelConfigId?: string,attachmentIds:string[]=[],onAccepted?:(id:string)=>void,knowledge?:ServerMessage['knowledge'],modelName?:string,options?:ChatOptions) {
    const text = draft.value.trim(); if ((!text && !attachmentIds.length) || isSending.value) return;
    if (!modelConfigId) { error.value = '请先配置并选择已启用的聊天模型'; return; }
    const origin = currentId.value;
    await generate(origin, modelConfigId, text, '/stream', { ...options,conversationId: origin || undefined, modelConfigId, content: text,...(attachmentIds.length?{attachmentIds}:{}),...(knowledge?.baseIds.length?{knowledge}:{}) },id=>{
      onAccepted?.(id);
      acceptDraft(origin,id,text,modelConfigId);
    },modelName);
  }
  async function stopGeneration(id = currentId.value) {
    const entry = controllers.get(id); if (!entry) { const taskId = jobs.get(id); if (taskId) await perform(async () => { await chatApi.stop(taskId, token); }); return; }
    entry.stopRequested = true;
    if (entry.taskId) await perform(async () => { await chatApi.stop(entry.taskId!, token); });
  }
  function regenerate(modelConfigId?: string,modelName?:string,options?:ChatOptions) { return generate(currentId.value, modelConfigId, '', '/regenerate', { ...options,conversationId: currentId.value, modelConfigId },undefined,modelName); }
  function editMessage(id: string | number, content: string, modelConfigId?: string,modelName?:string,options?:ChatOptions) { return generate(currentId.value, modelConfigId, '', `/messages/${id}/edit`, { ...options,content, modelConfigId },undefined,modelName); }
  const syncing=new Set<string>();
  async function sync(id:string,job:string){
    if(disposed||controllers.has(id)||reads.has(id)||syncing.has(id))return;
    syncing.add(id);
    try {
      const data=await chatApi.snapshot(id,job);
      if(disposed||jobs.get(id)!==job||data.taskId!==job||controllers.has(id))return;
      if(data.phase==='ended'){
        if(!disposed && currentId.value===id)await loadMessages(id,'refresh');
        if(currentId.value===id&&messages.value.some(m=>m.id===data.messageId&&m.status==='generating'))return;
        jobs.delete(id);await reload();
      }else if(currentId.value===id){
        const reply=messages.value.find(m=>m.id===data.messageId);
        if(!reply)await loadMessages(id,'refresh');
        else if(reply.status==='generating')Object.assign(reply,{text:data.content,reasoning:data.reasoningContent,phase:data.phase,webSources:data.webSources,webSearchNotice:data.webSearchNotice});
      }
      if(error.value==='连接中断，正在同步后台任务…')error.value='';
    } catch {if(!disposed && currentId.value===id)error.value='连接中断，正在同步后台任务…';}
    finally {syncing.delete(id);}
  }
  watch(search, () => { clearTimeout(searchTimer); searchTimer = setTimeout(() => { void perform(reload); }, 300); });
  function reconnect(){
    if(!disposed && token===localStorage.getItem('token'))void perform(async()=>{
      await reload();
      if(!navigation && !currentId.value && !draft.value && conversations.value.length)await selectConversation(conversations.value[0].id);
      else await loadMessages(currentId.value,'refresh');
    });
  }
  onMounted(() => {
    if(typeof window!=='undefined')window.addEventListener('online',reconnect);
    initialization = perform(async () => {
      await reload();
      if (!navigation && !currentId.value && !draft.value && !isSending.value && conversations.value[0]) await selectConversation(conversations.value[0].id);
    });
    polling = setInterval(() => {
      for(const [id,job] of jobs)void sync(id,job);
    }, 1500);
  });
  onUnmounted(() => {
    if(typeof window!=='undefined')window.removeEventListener('online',reconnect);
    disposed = true; sequence++; clearTimeout(searchTimer); clearInterval(polling);
    controllers.forEach(entry => entry.controller.abort());
  });
  return { conversations, currentId, current, messages, draft, search, groups, isSending, error, loading, listError, messageError, reading, hasEarlier,
    loadEarlier:()=>loadMessages(currentId.value,'earlier'), acceptImage, demoMode:false, ready:()=>initialization,
    reload:()=>perform(async()=>{await reload();await loadMessages(currentId.value,'refresh');}),
    selectConversation, createConversation, deleteConversation, renameConversation, togglePin, saveConversationModel,
    sendDemo, stopGeneration, regenerate, editMessage };
}
