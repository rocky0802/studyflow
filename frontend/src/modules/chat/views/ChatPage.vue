<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import AppIcon from '@/shared/components/AppIcon.vue';
import ModelSelector from '@/shared/components/ModelSelector.vue';
import MarkdownRenderer from '@/shared/components/MarkdownRenderer.vue';
import { useSettingsStore } from '@/modules/settings/stores/settings.store';
import { useProviderStore } from '@/modules/provider/stores/provider.store';
import { useChatConversations } from '../composables/useChatConversations';
import ConversationMenu from '../components/ConversationMenu.vue';
import ChatComposer from '../components/ChatComposer.vue';
import WelcomeGreeting from '../components/WelcomeGreeting.vue';
import WelcomeWeather from '../components/WelcomeWeather.vue';
import LearningPrompts from '../components/LearningPrompts.vue';
import '../styles/chat.css';
import { consumeOcrChat } from '@/modules/ocr/utils/chat-handoff';

const providerStore = useProviderStore();
const route = useRoute(); const router = useRouter();
const { settings } = useSettingsStore();
const { currentId, current, messages, draft, search, groups, isSending, ready, createConversation, selectConversation: selectConversationFromStore, deleteConversation, renameConversation, togglePin, sendDemo, stopGeneration, error, loading, demoMode, regenerate, editMessage, saveConversationModel, reload } = useChatConversations();
const selectedModelId = ref(providerStore.models.find(model => model.isDefault)?.id || providerStore.models[0]?.id || '');
const selectedModel = computed(() => providerStore.models.find(model => model.id === selectedModelId.value && model.enabled && model.types.includes('chat') && providerStore.providers.some(provider => provider.id === model.providerId && provider.enabled)));
const sidebarCollapsed = ref(false);
const mobileConversationsOpen = ref(false);
const isMobile = ref(false);
const historyToggle = ref<HTMLButtonElement>();
const historyPanel = ref<HTMLElement>();
const composer = ref<InstanceType<typeof ChatComposer>>();
const messageList = ref<HTMLElement>();
const followLatest = ref(true);
const copiedId = ref<number | string>();
const editingId = ref<number | string>();
const editedText = ref('');
const editDialog = ref<HTMLDialogElement>();
watch(() => [current.value?.modelConfigId, providerStore.models.length], () => { selectedModelId.value = current.value?.modelConfigId || providerStore.models.find(model => model.isDefault)?.id || providerStore.models[0]?.id || ''; }, { immediate: true });
function chooseModel(id: string) { selectedModelId.value = id; saveConversationModel(id); }
function openEdit(id: number | string, text: string) { editingId.value = id; editedText.value = text; editDialog.value?.showModal(); }
function submitEdit() { if (editingId.value !== undefined && editedText.value.trim()) { void editMessage(editingId.value, editedText.value.trim(), selectedModelId.value); editDialog.value?.close(); } }
let copiedTimer: number | undefined;
let media: MediaQueryList;
function updateMobile() { isMobile.value = media.matches; mobileConversationsOpen.value = false; }
function closeHistory() { if (isMobile.value) { mobileConversationsOpen.value = false; historyToggle.value?.focus(); } else sidebarCollapsed.value = true; }
async function openHistory() { if (isMobile.value) { mobileConversationsOpen.value = true; await nextTick(); historyPanel.value?.querySelector<HTMLButtonElement>('button')?.focus(); } else sidebarCollapsed.value = false; }
function scrollToLatest(smooth = true) {
  nextTick(() => {
    const reduced = window.matchMedia('(prefers-reduced-motion: reduce)').matches || document.documentElement.dataset.motion === 'off';
    messageList.value?.scrollTo({ top: messageList.value.scrollHeight, behavior: smooth && !reduced ? 'smooth' : 'auto' });
  });
}
function onMessageScroll() { if (messageList.value) followLatest.value = messageList.value.scrollHeight - messageList.value.scrollTop - messageList.value.clientHeight < 80; }
async function selectConversation(id: string) { await selectConversationFromStore(id); mobileConversationsOpen.value = false; followLatest.value = true; scrollToLatest(false); }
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
function sendMessage() { sendDemo(demoMode ? selectedModel.value?.displayName : selectedModel.value?.id); followLatest.value = true; scrollToLatest(); }
async function copyMessage(id: number | string, text: string) {
  try { await navigator.clipboard.writeText(text); copiedId.value = id; window.clearTimeout(copiedTimer); copiedTimer = window.setTimeout(() => { copiedId.value = undefined; }, 1800); } catch { copiedId.value = undefined; }
}
function historyKeydown(event: KeyboardEvent) {
  if (!isMobile.value || !mobileConversationsOpen.value) return;
  if (document.querySelector('dialog[open], .conversation-menu')) return;
  if (event.key === 'Escape') { closeHistory(); return; }
  if (event.key !== 'Tab') return;
  const items = Array.from(historyPanel.value?.querySelectorAll<HTMLElement>('button,input') || []).filter(item => item.getClientRects().length);
  const first = items[0], last = items[items.length - 1];
  if (event.shiftKey && document.activeElement === first) { event.preventDefault(); last?.focus(); }
  else if (!event.shiftKey && document.activeElement === last) { event.preventDefault(); first?.focus(); }
}
watch(() => messages.value.map(message => message.text).join(''), () => { if (followLatest.value) scrollToLatest(); });
watch(currentId, () => { followLatest.value = true; scrollToLatest(false); });
onMounted(() => { media = window.matchMedia('(max-width: 900px)'); updateMobile(); media.addEventListener('change', updateMobile); document.addEventListener('keydown', historyKeydown); void receiveOcrDraft(); });
onUnmounted(() => { media?.removeEventListener('change', updateMobile); document.removeEventListener('keydown', historyKeydown); window.clearTimeout(copiedTimer); });
</script>

<template>
  <section class="chat-workspace" aria-label="AI 学习对话">
    <button v-if="isMobile && mobileConversationsOpen" class="conversation-backdrop" type="button" aria-label="关闭历史对话" tabindex="-1" @click="closeHistory"></button>
    <aside ref="historyPanel" class="conversation-sidebar" :class="{ collapsed: sidebarCollapsed, 'mobile-visible': mobileConversationsOpen }" :inert="isMobile ? !mobileConversationsOpen : sidebarCollapsed" :role="isMobile && mobileConversationsOpen ? 'dialog' : undefined" :aria-modal="isMobile && mobileConversationsOpen ? true : undefined" aria-label="历史对话">
      <div class="conversation-head"><strong>历史对话</strong><button class="chat-icon-button" type="button" aria-label="收起历史对话" title="收起历史对话" @click="closeHistory"><AppIcon name="panel-left" :size="18" /></button></div>
      <button class="new-conversation" type="button" @click="newConversation"><AppIcon name="plus" :size="18" /><span>新建对话</span></button>
      <div class="conversation-search"><AppIcon name="search" :size="16" /><input v-model="search" type="search" placeholder="搜索历史对话" aria-label="搜索历史对话" /></div>
      <div class="conversation-list">
        <section v-for="group in groups" :key="group.label" class="conversation-group"><h3>{{ group.label }}</h3>
          <div v-for="conversation in group.items" :key="conversation.id" class="conversation-item" :class="{ active: currentId === conversation.id }">
            <button class="conversation-select" type="button" :title="conversation.title" :aria-current="currentId === conversation.id ? 'true' : undefined" @click="selectConversation(conversation.id)"><span>{{ conversation.title }}</span></button>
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
        <ModelSelector :model-id="selectedModelId" @update:model-id="chooseModel" :types="['chat']" placeholder="选择聊天模型" />
      </header>
      <p v-if="error || providerStore.error" class="provider-notice" role="alert">{{ error || providerStore.error }} <button type="button" @click="reload(); providerStore.initialize()">重试</button></p>
      <div class="chat-body" :class="{ 'is-empty': !messages.length }">
        <div v-if="!messages.length" class="chat-welcome-intro"><WelcomeWeather /><WelcomeGreeting /></div>
        <div v-else ref="messageList" class="chat-message-scroll" aria-label="对话消息" @scroll="onMessageScroll">
          <div class="message-thread">
            <article v-for="message in messages" :key="message.id" class="chat-message" :class="message.role">
              <div v-if="message.role === 'assistant'" class="message-avatar"><AppIcon name="bot" :size="18" /></div>
              <div :class="message.role === 'user' ? 'user-message-wrapper' : 'message-content'">
                <div v-if="message.role === 'assistant'" class="message-meta"><strong>StudyFlow</strong><span>{{ message.model || selectedModel?.displayName }}{{ demoMode ? ' · 演示' : '' }}</span></div>
                <div :class="{ 'user-message-bubble': message.role === 'user' }">
                  <MarkdownRenderer v-if="message.role === 'assistant' && settings.chat.markdown" :content="message.text" />
                  <p v-else class="message-plain">{{ message.text }}</p>
                  <details v-if="message.reasoning"><summary>推理摘要</summary><p class="message-plain">{{ message.reasoning }}</p></details>
                  <p v-if="message.error" role="alert">{{ message.error }}</p>
                  <small v-if="message.status === 'stopped'">已停止生成</small>
                </div>
                <div :class="message.role === 'user' ? 'user-message-actions' : 'message-actions'">
                  <button v-if="!demoMode && !isSending && message.role === 'user'" type="button" aria-label="编辑并重新生成" title="编辑并重新生成" @click="openEdit(message.id, message.text)"><AppIcon name="pencil" :size="16" /></button>
                  <button v-if="!demoMode && !isSending && message.role === 'assistant' && message.id === messages.at(-1)?.id" type="button" aria-label="重新生成回复" @click="regenerate(selectedModelId)"><AppIcon name="refresh" :size="16" /></button>
                  <button type="button" :title="copiedId === message.id ? '已复制' : '复制消息'" :aria-label="copiedId === message.id ? '已复制消息' : '复制消息'" @click="copyMessage(message.id, message.text)"><AppIcon :name="copiedId === message.id ? 'check' : 'copy'" :size="16" /></button>
                </div>
              </div>
            </article>
            <div v-if="isSending" class="typing-indicator" role="status"><AppIcon name="clock" :size="15" /><span>{{ demoMode ? '正在准备演示回复' : '正在生成回复…' }}</span></div>
          </div>
        </div>
        <div v-if="messages.length && !followLatest" class="scroll-latest-wrap"><button class="scroll-latest" type="button" @click="followLatest = true; scrollToLatest()"><AppIcon name="arrow-up" :size="15" />返回最新</button></div>
        <ChatComposer ref="composer" v-model="draft" :sending="isSending" :capabilities="selectedModel?.capabilities || []" @send="sendMessage" @stop="stopGeneration()" />
        <LearningPrompts v-if="!messages.length" @choose="setPrompt" />
        <p class="chat-safety-note">{{ demoMode ? '当前为演示对话，未调用真实模型' : 'AI 可能会犯错，请核对重要信息。' }}</p>
      </div>
    </section>
    <dialog ref="editDialog" class="chat-edit-dialog" aria-labelledby="edit-message-title"><form @submit.prevent="submitEdit"><h3 id="edit-message-title">编辑并重新生成</h3><textarea v-model="editedText" maxlength="32000" rows="6" aria-label="编辑消息内容"></textarea><p>后续回复会形成新的当前分支，旧分支保留在服务器。</p><div><button type="button" @click="editDialog?.close()">取消</button><button type="submit" :disabled="!editedText.trim()">重新生成</button></div></form></dialog>
  </section>
</template>
<style scoped>.chat-edit-dialog{max-width:min(520px,calc(100vw - 32px));width:100%;padding:24px;border:1px solid var(--line);border-radius:12px;background:var(--surface);color:var(--text)}.chat-edit-dialog::backdrop{background:#0f172a66}.chat-edit-dialog textarea{width:100%;resize:vertical;padding:12px;border:1px solid var(--line);border-radius:8px;background:var(--surface-muted);color:var(--text)}.chat-edit-dialog p{font-size:12px;color:var(--text-muted)}.chat-edit-dialog form>div{display:flex;gap:8px;justify-content:flex-end}.chat-edit-dialog button{padding:8px 16px;border:1px solid var(--line);border-radius:6px;background:var(--surface-muted);color:var(--text);cursor:pointer}</style>
