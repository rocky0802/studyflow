<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import AppIcon from '@/shared/components/AppIcon.vue';
import ModelSelector from '@/shared/components/ModelSelector.vue';
import MarkdownRenderer from '@/shared/components/MarkdownRenderer.vue';
import { useSettingsStore } from '@/modules/settings/stores/settings.store';
import { useProviderStore } from '@/modules/provider/stores/provider.store';
import { effortLabels } from '@/modules/provider/utils/routing';
import { branding } from '@/shared/config/branding';
import { useComposerModels } from '../composables/useComposerModels';
import { useMessageScroll } from '../composables/useMessageScroll';
import { useChatConversations } from '../composables/useChatConversations';
import ConversationMenu from '../components/ConversationMenu.vue';
import ChatComposer from '../components/ChatComposer.vue';
import AgentSteps from '../components/AgentSteps.vue';
import { useAgentSteps } from '../composables/useAgentSteps';
import type { AgentMode } from '../api/chat.api';
import ImageTaskResult from '../components/ImageTaskResult.vue';
import ChatAttachments from '../components/ChatAttachments.vue';
import MessageAttachment from '../components/MessageAttachment.vue';
import { useAttachments,type DraftFile } from '../composables/useAttachments';
import { apiRequest,ApiError } from '@/shared/api/client';
import ImageParametersForm from '@/modules/provider/components/ImageParametersForm.vue';
import type { ImageTask } from '../api/images.api';
import WelcomeGreeting from '../components/WelcomeGreeting.vue';
import WelcomeWeather from '../components/WelcomeWeather.vue';
import LearningPrompts from '../components/LearningPrompts.vue';
import '../styles/chat.css';
import { consumeOcrChat } from '@/modules/ocr/utils/chat-handoff';
import { knowledgeApi,textFile } from '@/modules/knowledge/api/knowledge.api';
import type { KnowledgeBase,KnowledgeSelection } from '@/modules/knowledge/types/knowledge.types';
import KnowledgeSources from '@/modules/knowledge/components/KnowledgeSources.vue';
import { stageLearningTask } from '@/modules/learning/handoff';

const providerStore = useProviderStore();
const route = useRoute(); const router = useRouter();
function addLearningTask(text: string) {
  stageLearningTask(text);
  void router.push({ path: '/learning', query: { action: 'new' } });
}
const settingsStore = useSettingsStore();
const { settings } = settingsStore;
void settingsStore.syncChatSettings().catch(() => {});
const { currentId, current, messages, draft, search, groups, isSending, ready, createConversation, selectConversation: selectConversationFromStore, deleteConversation, renameConversation, togglePin, sendDemo, stopGeneration, error, loading, listError, messageError, demoMode, regenerate, editMessage, saveConversationModel, reload,reading,hasEarlier,loadEarlier,acceptImage } = useChatConversations();
const {items,blocked,error:fileError,add,remove,retry,clear}=useAttachments(currentId);
const {imageMode,operation,selectedModel,selectedModelId,textModel,params,allowed,canMask,sanitize,choose,toggleCreation,startImage,modeNotice,promote}=useComposerModels(currentId,current,items);
const {agentSteps,agentIssue,refreshSteps}=useAgentSteps(currentId,messages,isSending,demoMode);
const tools=ref<Record<string,{web:boolean;effort:string;mode:AgentMode}>>({});
const tool=computed(()=>tools.value[currentId.value] ??= {web:false,effort:'',mode:'normal'});
const levels=computed(()=>Object.keys(effortLabels).filter(level=>(selectedModel.value?.availableEfforts ?? selectedModel.value?.routing?.reasoningEfforts)?.includes(level)));
watch([selectedModelId,levels],()=>{if(!levels.value.includes(tool.value.effort))tool.value.effort='';});
const options=computed(()=>({agentMode:tool.value.mode==='normal'?undefined:tool.value.mode,webSearch:tool.value.web || undefined,reasoningEffort:levels.value.includes(tool.value.effort)?tool.value.effort:undefined,temperature:settings.chat.temperature??undefined,topP:settings.chat.topP??undefined,contextWindow:settings.chat.contextWindow??undefined,maxTokens:settings.chat.maxOutputTokens??undefined}));
const phaseLabel=computed(()=>({planning:'正在规划步骤…',executing:'正在执行工具…',confirming:'等待你确认操作',searching:'正在搜索网络资料…',organizing:'正在整理搜索结果…',thinking:'正在思考…',pending:'等待生成…',generating:'正在生成回复…'}[messages.value.at(-1)?.phase || ''] || '正在生成回复…'));
const {messageList,followLatest,positioning,scrollToLatest,onMessageScroll,prepend}=useMessageScroll(currentId,messages);
const avatarFailed=ref(false);
const audioModels=computed(()=>providerStore.available('asr'));
const advanced=ref<HTMLDialogElement>();
const maskPicker=ref<HTMLInputElement>();
const confirmDialog=ref<HTMLDialogElement>();
const confirmGeneration=ref(false);
const configurable=computed(()=>!!(allowed.value.length || canMask.value));
const accept='.png,.jpg,.jpeg,.webp,.gif,.doc,.docx,.ppt,.pptx,.xls,.xlsx,.pdf,.txt,.md,.csv,.tsv,.json,.xml,.java,.py,.js,.ts,.html,.css,.sql,.cpp,.c,.go,.yaml,.yml,.mp3,.wav,.m4a,.webm,.zip,.rar,.7z,.mp4,.mov';
const imageSubmissions=ref(new Set<string>());
const savingToLibrary=ref(false);
const submitting=computed(()=>savingToLibrary.value || imageSubmissions.value.has(currentId.value));
const library=ref<KnowledgeBase[]>([]),libraryDialog=ref<HTMLDialogElement>(),saveText=ref(''),saveId=ref(''),libraryNotice=ref('');
const selections=ref<Record<string,KnowledgeSelection>>({});
const selectedKnowledge=computed(()=>selections.value[currentId.value] || [...messages.value].reverse().find(m=>m.role==='assistant' && !m.imageTaskId)?.knowledge);
const selectedIds=computed(()=>selectedKnowledge.value?.baseIds||[]);
async function openLibrary(text='',source='') {
  const id=currentId.value;libraryNotice.value='';saveText.value=text;saveId.value=source;
  try {library.value=await knowledgeApi.list();if(currentId.value===id)libraryDialog.value?.showModal();}catch(e){error.value=(e as Error).message;}
}
function selectKnowledge(ids:string[],allow=selectedKnowledge.value?.allowGeneral||false,allDocs=false){
  const documentIds=!allDocs&&ids.length===1&&selectedIds.value[0]===ids[0]?selectedKnowledge.value?.documentIds:undefined;
  selections.value[currentId.value]={baseIds:ids,allowGeneral:allow,documentIds};
}
async function useBase(b:KnowledgeBase){
  if(!saveText.value){selectKnowledge(selectedIds.value.includes(b.id)?selectedIds.value.filter(i=>i!==b.id):[...selectedIds.value,b.id]);return;}
  if(submitting.value)return;savingToLibrary.value=true;
  try {await knowledgeApi.upload(b.id,textFile('对话-'+saveId.value,saveText.value),undefined,{sourceType:'CHAT',sourceId:saveId.value});libraryNotice.value='已提交处理，可在知识库查看进度';}
  catch(e){libraryNotice.value=(e as Error).message;}finally{savingToLibrary.value=false;}
}
watch(currentId,()=>libraryDialog.value?.close());
watch(()=>selectedIds.value.join(','),async value=>{
  if(value && !library.value.length) try{library.value=await knowledgeApi.list();}catch(e){error.value=(e as Error).message;}
});
watch(selectedModelId,()=>advanced.value?.close());
watch(currentId,()=>{confirmDialog.value?.close();advanced.value?.close();editDialog.value?.close();});
const sidebarCollapsed = ref(false);
const mobileConversationsOpen = ref(false);
const isMobile = ref(false);
const historyToggle = ref<HTMLButtonElement>();
const historyPanel = ref<HTMLElement>();
const composer = ref<InstanceType<typeof ChatComposer>>();
const copiedId = ref<number | string>();
const editingId = ref<number | string>();
const editedText = ref('');
let originalEdit = '';
const editDialog = ref<HTMLDialogElement>();
watch([()=>route.query.imageModel,()=>providerStore.models],async ([id])=>{
  if(demoMode || typeof id!=='string' || !providerStore.models.length) return;
  await nextTick();await ready();
  if(route.query.imageModel!==id) return;
  if(!providerStore.available(['generate','edit']).some(m=>m.id===id)) { error.value='图片模型不可用，请检查模型配置';return; }
  startImage(id);
  void router.replace({query:{...route.query,imageModel:undefined}});
},{immediate:true});
function chooseModel(id: string) {
  if (isSending.value || submitting.value) return;
  choose(id);
  if (!imageMode.value && selectedModelId.value===id && current.value?.modelConfigId !== id) saveConversationModel(id);
}
function pickMask() {
  const input=maskPicker.value;if(!input?.files?.length) return;
  add([input.files[0]],true);input.value='';
}
function dictate(file:DraftFile) {
  const value=[draft.value,file.transcript].filter(Boolean).join('\n');
  if(value.length>(imageMode.value?8000:32000)) {fileError.value='文字过长，请保留转录附件并直接提问。';return;}
  draft.value=value;remove(file);composer.value?.focus();
}
function reference(file:File,modelId?:string) {
  if(isSending.value || submitting.value) return;
  startImage(modelId,true);
  void add([file]);error.value='';
  nextTick(()=>composer.value?.focus());
}
function reuse(task:ImageTask,file?:File) {
  if(isSending.value || submitting.value) return;
  if(file) {reference(file,task.modelConfigId);return;}
  const edit=task.protocol==='OPENAI_IMAGE_EDITS';
  const match=startImage(task.modelConfigId,edit);
  draft.value=task.prompt;
  params.value=sanitize(task.parameters);
  error.value=match?.id!==task.modelConfigId ? '原图片模型不可用，请确认当前模型。' : edit ? '请添加参考图后再发送。' : '';
  nextTick(()=>composer.value?.focus());
}
function openEdit(id: number | string, text: string) { editingId.value = id; originalEdit = editedText.value = text; editDialog.value?.showModal(); }
function closeEdit() { if (editedText.value === originalEdit || confirm('确定放弃未保存的消息编辑？')) editDialog.value?.close(); }
function submitEdit() { if (editingId.value !== undefined && editedText.value.trim()) { scrollToLatest();void editMessage(editingId.value, editedText.value.trim(), selectedModelId.value,selectedModel.value?.displayName,options.value); editDialog.value?.close(); } }
let copiedTimer: number | undefined;
let media: MediaQueryList;
function updateMobile() { isMobile.value = media.matches; mobileConversationsOpen.value = false; }
function closeHistory() { if (isMobile.value) { mobileConversationsOpen.value = false; historyToggle.value?.focus(); } else sidebarCollapsed.value = true; }
async function openHistory() { if (isMobile.value) { mobileConversationsOpen.value = true; await nextTick(); historyPanel.value?.querySelector<HTMLButtonElement>('button')?.focus(); } else sidebarCollapsed.value = false; }
function selectConversation(id: string) { mobileConversationsOpen.value = false; if(currentId.value===id) scrollToLatest(); else void selectConversationFromStore(id); }
function newConversation() { createConversation(); mobileConversationsOpen.value = false; nextTick(() => composer.value?.focus()); }
function setPrompt(prompt: string) { draft.value = prompt; nextTick(() => composer.value?.focus()); }
async function receiveOcrDraft() {
  const key = route.query.ocrDraft;
  if (typeof key !== 'string') return;
  const handoff = consumeOcrChat(key);
  if (handoff) {
    await ready();
    if (!handoff.conversationId) await createConversation();
    if (handoff.conversationId && !(await selectConversationFromStore(handoff.conversationId))) error.value = '指定会话不存在或无法访问，OCR 文字已填入当前对话草稿。';
    draft.value = handoff.content;
  } else error.value = 'OCR 草稿已过期、已使用或当前登录状态已改变。请从 OCR 页面重新发送。';
  await router.replace({ path: '/chat', query: { ...route.query, ocrDraft: undefined } });
  nextTick(() => composer.value?.focus());
}
async function sendMessage(confirmReferences=false) {
  if(isSending.value || submitting.value || blocked.value || modeNotice.value || (!draft.value.trim()&&(imageMode.value||!items.value.some(a=>!a.mask)))) return;
  scrollToLatest();
  if(demoMode) {void sendDemo(selectedModel.value?.displayName);return;}
  const model=selectedModel.value, id=currentId.value, text=draft.value;
  if(!model) {error.value='请选择可用的模型';return;}
  const attachmentIds=items.value.filter(a=>!a.mask).map(a=>a.id);
  function accepted(realId:string) {
    clear(id);
    if(!id) {
      promote(realId);
      if(tools.value[id]){tools.value[realId]=tools.value[id];delete tools.value[id];}
      if(selections.value[id]) {selections.value[realId]=selections.value[id];delete selections.value[id];}
    }
  }
  if(!imageMode.value) {
    void sendDemo(model.id,attachmentIds,accepted,selectedKnowledge.value,model.displayName,options.value);
    return;
  }
  imageSubmissions.value.add(id);error.value='';
  try {
    const result=await apiRequest<{action:string;task?:ImageTask}>('/chat/dispatch',{method:'POST',body:JSON.stringify({
      modelConfigId:model.id,conversationId:id || undefined,content:text.trim(),attachmentIds,confirmReferences,
      maskId:items.value.find(a=>a.mask)?.id,imageIntent:true,explicitMode:true,parameters:sanitize(params.value)
    })});
    const realId=result.task?.conversationId;
    if(result.action!=='IMAGE' || !realId || (id && realId!==id)) throw new Error('无法确认图片任务，请检查会话记录');
    accepted(realId);
    await acceptImage(id,realId,text);
  } catch(e) {
    if(currentId.value!==id) return;
    if(e instanceof ApiError && (e.code==='CONFIRM_REFERENCES' || e.code==='CONFIRM_GENERATION')) {
      confirmGeneration.value=e.code==='CONFIRM_GENERATION';confirmDialog.value?.showModal();
    }
    else error.value=(e instanceof Error?e.message:'提交失败')+(imageMode.value && !(e instanceof ApiError)?' 请先核对历史记录，避免重复生成。':'');
  } finally { imageSubmissions.value.delete(id); }
}
async function copyMessage(id: number | string, text: string) {
  try { await navigator.clipboard.writeText(text); copiedId.value = id; window.clearTimeout(copiedTimer); copiedTimer = window.setTimeout(() => { copiedId.value = undefined; }, 1800); } catch { copiedId.value = undefined; }
}
function historyKeydown(event: KeyboardEvent) {
  if (!isMobile.value || !mobileConversationsOpen.value) return;
  if (event.defaultPrevented || document.documentElement.classList.contains('has-overlay') || document.querySelector('dialog:modal, .conversation-menu')) return;
  if (event.key === 'Escape') { event.preventDefault(); closeHistory(); return; }
  if (event.key !== 'Tab') return;
  const items = Array.from(historyPanel.value?.querySelectorAll<HTMLElement>('button,input') || []).filter(item => item.getClientRects().length);
  const first = items[0], last = items[items.length - 1];
  if (event.shiftKey && document.activeElement === first) { event.preventDefault(); last?.focus(); }
  else if (!event.shiftKey && document.activeElement === last) { event.preventDefault(); first?.focus(); }
}
async function openFromNotification() {
  const id=route.query.conversation;
  if(typeof id!=='string'||!/^[-\w]{1,36}$/.test(id)) return;
  await ready();
  if(route.query.conversation!==id) return;
  if(!await selectConversationFromStore(id)) error.value='关联的对话不存在或不可访问。';
  await router.replace({query:{...route.query,conversation:undefined}});
}
onMounted(openFromNotification);
watch(()=>route.query.conversation,openFromNotification);
onMounted(() => { media = window.matchMedia('(max-width: 900px)'); updateMobile(); media.addEventListener('change', updateMobile); document.addEventListener('keydown', historyKeydown); void receiveOcrDraft(); });
onUnmounted(() => { media?.removeEventListener('change', updateMobile); document.removeEventListener('keydown', historyKeydown); window.clearTimeout(copiedTimer); });
</script>

<template>
  <section class="chat-workspace" :data-active-conversation="currentId" aria-label="AI 学习对话">
    <button v-if="isMobile && mobileConversationsOpen" class="conversation-backdrop" type="button" aria-label="关闭历史对话" tabindex="-1" @click="closeHistory"></button>
    <aside ref="historyPanel" class="conversation-sidebar" :class="{ collapsed: sidebarCollapsed, 'mobile-visible': mobileConversationsOpen }" :inert="isMobile ? !mobileConversationsOpen : sidebarCollapsed" :role="isMobile && mobileConversationsOpen ? 'dialog' : undefined" :aria-modal="isMobile && mobileConversationsOpen ? true : undefined" aria-label="历史对话">
      <div class="conversation-head"><strong>历史对话</strong><button class="chat-icon-button" type="button" aria-label="收起历史对话" title="收起历史对话" @click="closeHistory"><AppIcon name="panel-left" :size="18" /></button></div>
      <button class="new-conversation" type="button" @click="newConversation"><AppIcon name="plus" :size="18" /><span>新建对话</span></button>
      <div class="conversation-search"><AppIcon name="search" :size="16" /><input v-model="search" type="search" placeholder="搜索历史对话" aria-label="搜索历史对话" /></div>
      <div class="conversation-list">
        <section v-for="group in groups" :key="group.label" class="conversation-group"><h3>{{ group.label }}</h3>
          <div v-for="conversation in group.items" :key="conversation.id" class="conversation-item" :class="{ active: currentId === conversation.id }">
            <button class="conversation-select" type="button" :title="conversation.title" :aria-current="currentId === conversation.id ? 'true' : undefined" @click="selectConversation(conversation.id)"><AppIcon v-if="conversation.activeJobId" name="clock" :size="13" title="正在生成"/><span>{{ conversation.title }}</span></button>
            <ConversationMenu :conversation="conversation" @rename="renameConversation(conversation.id, $event)" @pin="togglePin(conversation.id)" @delete="deleteConversation(conversation.id)" />
          </div>
        </section>
        <p v-if="!groups.length" class="conversation-empty">没有找到相关对话</p>
      </div>
      <div class="conversation-footer"><AppIcon name="info" :size="14" /><span>{{ demoMode ? '演示会话 · 仅本次访问保留' : loading ? '正在加载历史会话…' : '历史会话已保存至服务器' }}</span></div>
    </aside>
    <section class="chat-main" :inert="isMobile && mobileConversationsOpen">
      <header class="chat-header">
        <div class="chat-header-left"><button v-if="isMobile || sidebarCollapsed" ref="historyToggle" class="chat-icon-button" type="button" aria-label="展开历史对话" title="展开历史对话" @click="openHistory"><AppIcon name="panel-left" :size="18" /></button><strong class="chat-session-title" :title="current?.title">{{ current?.title || '新对话' }}</strong></div>
        <ModelSelector :key="String(imageMode)" :model-id="selectedModelId" @update:model-id="chooseModel" :operation="operation" :disabled="submitting || isSending" />
      </header>
      <p v-if="error || providerStore.error" class="provider-notice" role="alert">{{ error || providerStore.error }} <button type="button" @click="reload(); providerStore.initialize()">重试</button></p>
      <p v-if="listError" class="provider-notice" role="alert">历史会话加载失败：{{ listError }} <button type="button" @click="reload">重试</button></p>
      <p v-if="messageError" class="provider-notice" role="alert">消息加载失败：{{ messageError }} <button type="button" @click="reload">重试</button></p>
      <div class="chat-body" :class="{ 'is-empty': !messages.length }">
        <p v-if="reading && !messages.length" role="status">正在加载对话…</p>
        <div v-else-if="!messages.length && !messageError" class="chat-welcome-intro"><WelcomeWeather /><WelcomeGreeting /></div>
        <div v-else :key="currentId" ref="messageList" class="chat-message-scroll" :class="{positioning}" aria-label="对话消息" @scroll="onMessageScroll">
          <div class="message-thread">
            <button v-if="hasEarlier" type="button" class="chat-earlier" :disabled="reading || isSending" @click="prepend(loadEarlier)">加载更早消息</button>
            <article v-for="message in messages" :key="message.id" class="chat-message" :class="message.role">
              <div v-if="message.role === 'assistant'" class="message-avatar"><img v-if="!avatarFailed" :src="branding.aiAvatar" :alt="branding.aiName" width="34" height="34" @error="avatarFailed=true" /><AppIcon v-else name="bot" :size="18" /></div>
              <div :class="message.role === 'user' ? 'user-message-wrapper' : 'message-content'">
                <div v-if="message.role === 'assistant'" class="message-meta">
                  <strong>{{ branding.aiName }}</strong><span>{{ settings.chat.showModel && message.model ? `· ${message.model}` : '' }}{{ demoMode ? ' · 演示' : '' }}</span>
                  <span v-if="message.reasoningEffort">思考强度：{{ effortLabels[message.reasoningEffort] }}</span>
                  <span v-if="message.reasoningTokens != null" title="服务商报告的推理用量">推理 {{ message.reasoningTokens }} Token</span>
                  <span v-if="!demoMode && message.learningProfileApplied && message.status !== 'failed'" title="仅表示本次请求已附带授权的档案信息">本次学习档案已启用</span>
                  <span v-if="!demoMode && message.memoryNotice" role="status">{{ message.memoryNotice }}</span>
                </div>
                <AgentSteps v-if="agentSteps[message.id]?.length" :steps="agentSteps[message.id]" @refresh="refreshSteps" @edit="draft=$event" />
                <MessageAttachment v-if="message.attachments?.length" :files="message.attachments" @reuse="reference" @attach="add([$event])" />
                <div v-if="message.role !== 'user' || message.text" :class="{ 'user-message-bubble': message.role === 'user' }">
                  <ImageTaskResult v-if="message.role==='assistant' && message.imageTaskId" :key="message.imageTaskId" :task-id="message.imageTaskId" :can-edit="providerStore.available('edit').length>0" @reuse="reuse" @reference="reference" />
                  <MarkdownRenderer v-else-if="message.role === 'assistant' && settings.chat.markdown" class="chat-reading" :content="message.text" :sources="message.webSources" :math="settings.chat.math" />
                  <p v-else class="message-plain" :class="{ 'chat-reading': message.text }">{{ message.text }}</p>
                  <KnowledgeSources :items="message.citations"/>
                  <details v-if="message.webSources?.length" class="web-sources"><summary>网络来源 · {{message.webSources.length}}</summary>
                    <template v-for="(source,index) in message.webSources" :key="`${index}-${source.url}`"><a v-if="/^https?:\/\//i.test(source.url)" :href="source.url" target="_blank" rel="noopener noreferrer">[W{{index+1}}] {{source.title}} · {{source.domain}}</a><small v-if="source.snippet">{{source.snippet}}</small><small v-if="source.publishedAt">{{source.publishedAt}}</small></template>
                  </details>
                  <p v-if="message.webSearchNotice" class="web-search-notice" role="status">{{ message.webSearchNotice }}</p>
                  <small v-if="message.knowledge?.allowGeneral && !message.citations?.length">未召回资料，本轮使用通用知识</small>
                  <small v-if="settings.chat.showTokens && message.role === 'assistant' && message.status === 'completed'" class="message-usage">
                    <template v-if="message.promptTokens != null || message.completionTokens != null">
                      Token 用量：输入 {{ message.promptTokens ?? '未提供' }} · 输出 {{ message.completionTokens ?? '未提供' }}<template v-if="message.totalTokens != null"> · 合计 {{ message.totalTokens }}</template>
                    </template>
                    <template v-else>Token 用量未提供</template>
                    <template v-if="!message.imageTaskId"> · 推理 {{message.reasoningTokens ?? '未提供'}} · 首字 {{message.firstTextMs==null?'未提供':`${message.firstTextMs} ms`}} · 总耗时 {{message.elapsedMs==null?'未提供':`${message.elapsedMs} ms`}}</template>
                  </small>
                  <details v-if="message.reasoning"><summary>推理摘要</summary><p class="message-plain">{{ message.reasoning }}</p></details>
                  <p v-if="message.error && !message.imageTaskId" role="alert">{{ message.error }}</p>
                  <small v-if="message.status === 'stopped' && !message.imageTaskId">已停止生成</small>
                </div>
                <div v-if="!message.imageTaskId || message.role==='user'" :class="message.role === 'user' ? 'user-message-actions' : 'message-actions'">
                  <button v-if="!demoMode&&message.text.trim()&&!isSending" type="button" aria-label="加入知识库" title="加入知识库" @click="openLibrary(message.text,String(message.id))"><AppIcon name="book" :size="16"/></button>
                  <button v-if="!demoMode && message.text.trim() && !isSending" type="button" aria-label="添加到学习任务" title="添加到学习任务" @click="addLearningTask(message.text)"><AppIcon name="check" :size="16" /></button>
                  <button v-if="!demoMode && !isSending && !imageMode && !message.imageTaskId && message.role === 'user'" type="button" aria-label="编辑并重新生成" title="编辑并重新生成" @click="openEdit(message.id, message.text)"><AppIcon name="pencil" :size="16" /></button>
                  <button v-if="!demoMode && !isSending && !imageMode && message.role === 'assistant' && message.id === messages.at(-1)?.id" type="button" aria-label="重新生成回复" @click="scrollToLatest();regenerate(selectedModelId,selectedModel?.displayName,options)"><AppIcon name="refresh" :size="16" /></button>
                  <button v-if="message.text.trim()" type="button" :title="copiedId === message.id ? '已复制' : '复制消息'" :aria-label="copiedId === message.id ? '已复制消息' : '复制消息'" @click="copyMessage(message.id, message.text)"><AppIcon :name="copiedId === message.id ? 'check' : 'copy'" :size="16" /></button>
                </div>
              </div>
            </article>
            <div v-if="isSending" class="typing-indicator" role="status"><AppIcon name="clock" :size="15" /><span>{{ demoMode ? '正在准备演示回复' : phaseLabel }}</span></div>
          </div>
        </div>
        <div v-if="messages.length && !followLatest" class="scroll-latest-wrap"><button class="scroll-latest" type="button" @click="scrollToLatest"><AppIcon name="arrow-up" :size="15" />返回最新</button></div>
        <ChatComposer :key="currentId" ref="composer" :conversation-id="currentId" v-model="draft" :sending="isSending" :submitting="submitting || isSending" :image="imageMode"
          v-model:web="tool.web" v-model:effort="tool.effort" :levels="levels" :text-model="textModel" :editing-image="items.some(i=>!i.mask)"
          :demo="demoMode" :accept="accept" :audio="audioModels.length>0" :configurable="configurable" :blocked="blocked || !!modeNotice" @add="add" @create="toggleCreation" @options="advanced?.showModal()" @send="sendMessage()" @stop="stopGeneration()">
          <template #agent>
            <button v-if="!demoMode" type="button" class="composer-tool" :aria-pressed="tool.mode==='agent'" :disabled="submitting||isSending"
              title="使用当前模型读取本账号业务数据。写入及授权范围外的发送需要确认。" @click="tool.mode=tool.mode==='agent'?'normal':'agent'"><AppIcon name="bot" :size="17"/>智能体</button>
          </template>
          <small v-if="agentIssue" role="alert">{{agentIssue}}</small>
          <template #knowledge><button v-if="!imageMode" class="composer-tool icon-only" type="button" :disabled="submitting||isSending" aria-label="选择知识库" title="选择知识库" @click="openLibrary()"><AppIcon name="book" :size="18"/></button></template>
          <div v-if="selectedIds.length&&!imageMode" class="chat-kb-chips"><button v-for="id in selectedIds" :key="id" type="button" :disabled="submitting||isSending" @click="selectKnowledge(selectedIds.filter(i=>i!==id))">{{library.find(b=>b.id===id)?.name||'已选知识库'}} ×</button>
            <button v-if="selectedKnowledge?.documentIds?.length" type="button" :disabled="submitting||isSending" @click="selectKnowledge(selectedIds,undefined,true)">限定 {{selectedKnowledge.documentIds.length}} 份资料 · 改用全库</button>
          </div>
          <ChatAttachments :items="items" :audio-models="audioModels" :disabled="submitting || isSending" @remove="remove" @retry="retry" @add="add" @dictate="dictate" @revise="setPrompt('返回修改版附件：'+draft.replace(/^返回修改版附件：/,''))" />
          <small v-if="fileError" role="alert">{{ fileError }}</small>
          <small v-if="modeNotice" role="status">{{ modeNotice }}</small>
        </ChatComposer>
        <LearningPrompts v-if="!reading && !messages.length && !imageMode && !items.length" @choose="setPrompt" />
        <p class="chat-safety-note">{{ demoMode ? '当前为演示对话，未调用真实模型' : submitting ? '正在提交…' : imageMode ? '添加图片即可编辑，发送可能产生费用。' : 'AI 可能会犯错，请核对重要信息。' }}</p>
      </div>
    </section>
    <dialog ref="editDialog" v-dialog-overlay="closeEdit" class="chat-edit-dialog" aria-labelledby="edit-message-title"><form @submit.prevent="submitEdit"><h3 id="edit-message-title">编辑并重新生成</h3><textarea v-model="editedText" maxlength="32000" rows="6" aria-label="编辑消息内容"></textarea><p>后续回复会形成新的当前分支，旧分支保留在服务器。</p><div><button type="button" @click="closeEdit">取消</button><button type="submit" :disabled="!editedText.trim()">重新生成</button></div></form></dialog>
    <dialog ref="libraryDialog" v-dialog-overlay class="chat-edit-dialog creation-dialog" aria-label="知识库">
      <header><strong>{{saveText?'将消息加入知识库':'选择知识库 · 最多 5 个'}}</strong><button type="button" aria-label="关闭" @click="libraryDialog?.close()"><AppIcon name="close"/></button></header>
      <p>索引和问答会将相应资料发送给配置的模型服务商，可能产生费用。</p>
      <button v-for="b in library" :key="b.id" :disabled="submitting||(!saveText&&!selectedIds.includes(b.id)&&(!(b.strategy==='KEYWORD'?b.documentCount:b.readyDocumentCount)||selectedIds.length>=5))" @click="useBase(b)">{{!saveText&&selectedIds.includes(b.id)?'✓ ':''}}{{b.name}} · {{b.strategy==='KEYWORD'?'关键词检索':b.readyDocumentCount?'已索引 '+b.readyDocumentCount+' 份':'暂无可用索引'}}</button>
      <template v-if="!saveText"><label><input type="checkbox" :checked="selectedKnowledge?.allowGeneral" @change="selectKnowledge(selectedIds,($event.target as HTMLInputElement).checked)"/> 无匹配时允许使用通用知识</label><button @click="selectKnowledge([],false);libraryDialog?.close()">不使用知识库</button></template>
      <p v-if="libraryNotice" role="status">{{libraryNotice}}</p><RouterLink to="/knowledge">管理知识库</RouterLink><button @click="libraryDialog?.close()">完成</button>
    </dialog>
    <dialog v-if="imageMode && configurable" ref="advanced" v-dialog-overlay class="chat-edit-dialog creation-dialog" aria-label="图片设置">
      <header><strong>图片设置</strong><button type="button" aria-label="关闭" @click="advanced?.close()"><AppIcon name="close" :size="18" /></button></header>
      <p>选择“默认”时不发送该参数，由上游模型决定。</p>
      <ImageParametersForm v-if="allowed.length" v-model="params" advanced :allowed="allowed" />
      <template v-if="canMask"><input ref="maskPicker" hidden type="file" accept="image/png" @change="pickMask" /><button type="button" @click="maskPicker?.click()">添加透明 PNG 遮罩（可选）</button></template>
      <button type="button" @click="advanced?.close()">完成</button>
    </dialog>
    <dialog ref="confirmDialog" v-dialog-overlay class="chat-edit-dialog creation-dialog" aria-label="确认参考图">
      <strong>{{ confirmGeneration?'按当前描述生成新图片？':'使用已添加的图片作为编辑参考图？' }}</strong>
      <p>将向 {{ selectedModel?.displayName }} 发送当前描述和附件，可能产生费用。如果只想提问，请返回并选择对话模型。</p>
      <button type="button" @click="confirmDialog?.close()">返回检查</button>
      <button type="button" @click="confirmDialog?.close();sendMessage(true)">{{ confirmGeneration?'确认生成':'确认编辑' }}</button>
    </dialog>
  </section>
</template>
<style scoped>
.web-sources{margin-top:12px;color:var(--text-soft);font-size:var(--font-size-sm)}.web-sources summary{cursor:pointer}.web-sources a{display:block;color:var(--text-brand);overflow-wrap:anywhere;margin-top:6px}
.creation-dialog{margin:auto;max-height:80dvh;overflow:auto}.creation-dialog header{display:flex;align-items:center;justify-content:space-between}.creation-dialog header button{display:grid;padding:5px;background:none;border:0;cursor:pointer}.creation-dialog>button{margin:12px 8px 0 0;cursor:pointer}.creation-dialog>button:hover{color:var(--text-brand);background:var(--accent-soft)}.creation-dialog p{line-height:1.65}.creation-dialog a{color:var(--text-brand)}
</style>
<style scoped>.chat-edit-dialog{max-width:min(520px,calc(100vw - 32px));width:100%;padding:24px;border:1px solid var(--line);border-radius:12px;background:var(--surface);color:var(--text)}.chat-edit-dialog::backdrop{background:#0f172a66}.chat-edit-dialog textarea{width:100%;resize:vertical;padding:12px;border:1px solid var(--line);border-radius:8px;background:var(--surface-muted);color:var(--text)}.chat-edit-dialog p{font-size:var(--font-size-label);color:var(--text-muted)}.chat-edit-dialog form>div{display:flex;gap:8px;justify-content:flex-end}.chat-edit-dialog button{padding:8px 16px;border:1px solid var(--line);border-radius:6px;background:var(--surface-muted);color:var(--text);cursor:pointer}</style>
