<script setup lang="ts">
import { computed, nextTick, onMounted, ref, watch } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import { useSettingsStore } from '@/modules/settings/stores/settings.store';
import type { ModelCapability } from '@/modules/provider/types/provider.types';
const props = defineProps<{ modelValue: string; sending: boolean; capabilities: ModelCapability[] }>();
const emit = defineEmits<{ 'update:modelValue': [value: string]; send: []; stop: [] }>();
const { settings } = useSettingsStore();
const input = ref<HTMLTextAreaElement>();
const composing = ref(false);
const value = computed({ get: () => props.modelValue, set: value => emit('update:modelValue', value) });
const shortcut = computed(() => settings.chat.sendShortcut === 'ctrl-enter' ? 'Ctrl / ⌘ + Enter 发送，Shift + Enter 换行' : 'Enter 发送，Shift + Enter 换行');
function resize() { if (input.value) { input.value.style.height = 'auto'; input.value.style.height = `${Math.min(Math.max(input.value.scrollHeight, 64), 220)}px`; } }
function keydown(event: KeyboardEvent) {
  if (event.isComposing || composing.value || event.key !== 'Enter' || event.shiftKey) return;
  const shouldSend = settings.chat.sendShortcut === 'ctrl-enter' ? event.ctrlKey || event.metaKey : !event.ctrlKey && !event.metaKey;
  if (shouldSend) { event.preventDefault(); if (!props.sending) emit('send'); }
}
function focus() { input.value?.focus(); }
watch(() => props.modelValue, () => nextTick(resize));
onMounted(resize);
defineExpose({ focus });
</script>
<template>
  <form class="chat-composer-modern" :aria-busy="sending" @submit.prevent="emit('send')">
    <textarea ref="input" v-model="value" rows="2" placeholder="有什么学习问题？尽管问我……" aria-label="学习问题" @keydown="keydown" @compositionstart="composing = true" @compositionend="composing = false"></textarea>
    <div class="composer-toolbar">
      <div class="composer-tools">
        <button class="composer-tool icon-only" type="button" disabled title="添加附件（待接入）" aria-label="添加附件（待接入）"><AppIcon name="paperclip" :size="19" /></button>
        <button class="composer-tool" type="button" disabled title="关联知识库（待接入）" aria-label="知识库（待接入）"><AppIcon name="book" :size="18" /><span>知识库</span></button>
        <button class="composer-tool" type="button" disabled title="联网搜索（待接入）" aria-label="联网搜索（待接入）"><AppIcon name="globe" :size="18" /><span>联网搜索</span></button>
        <button v-if="capabilities.includes('reasoning')" class="composer-tool" type="button" disabled title="深度推理（待接入）" aria-label="深度推理（待接入）"><AppIcon name="brain" :size="18" /><span>深度推理</span></button>
      </div>
      <div class="composer-submit-tools">
        <button class="composer-tool icon-only" type="button" disabled title="语音输入（待接入）" aria-label="语音输入（待接入）"><AppIcon name="mic" :size="19" /></button>
        <button v-if="sending" class="stop-button" type="button" title="停止生成" aria-label="停止生成" @click="emit('stop')"><span></span></button>
        <button v-else class="send-button-modern" type="submit" :disabled="!value.trim()" :title="shortcut" aria-label="发送消息"><AppIcon name="arrow-up" :size="20" /></button>
      </div>
    </div>
  </form>
</template>
