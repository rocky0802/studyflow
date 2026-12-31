<script setup lang="ts">
import { computed, ref } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import { useProviderStore } from '../stores/provider.store';
import type { ApiProtocol } from '../types/provider.types';
const props = defineProps<{ initialName?: string; requestError?: string }>();
const emit = defineEmits<{ close: []; submit: [data: { name: string; protocol: ApiProtocol; baseUrl: string }] }>();
const name = ref(props.initialName || '');
const protocol = ref<ApiProtocol>('openai-chat-completions');
const baseUrl = ref('');
const error = computed(() => !name.value.trim() ? '供应商名称不能为空' : !baseUrl.value.trim() ? '请输入 Base URL' : '');
const store = useProviderStore();
function close() {
  if (store.busy) return;
  if ((name.value !== (props.initialName || '') || baseUrl.value || protocol.value !== 'openai-chat-completions') && !confirm('确定放弃未保存的供应商配置？')) return;
  emit('close');
}
</script>
<template>
  <div v-overlay="close" class="provider-modal-backdrop"><section class="provider-dialog custom-dialog" role="dialog" aria-modal="true" aria-labelledby="custom-provider-title">
    <header class="dialog-header"><div><p class="dialog-kicker">CUSTOM PROVIDER</p><h2 id="custom-provider-title">自定义模型供应商</h2></div><button class="dialog-close" type="button" aria-label="关闭" @click="close"><AppIcon name="close" :size="18" /></button></header>
    <div class="dialog-form">
      <p v-if="requestError" class="field-error" role="alert">{{ requestError }}</p>
      <label>供应商名称<input v-model="name" placeholder="例如：公司模型网关" /></label>
      <label>新建对话模型默认协议<select v-model="protocol"><option value="openai-chat-completions">OpenAI Chat Completions</option><option value="openai-responses">OpenAI Responses</option></select></label>
      <label>Base URL<input v-model="baseUrl" placeholder="https://example.com/v1" /></label>
      <small>同一供应商可添加图片等不同协议的模型，实际接口由模型配置决定。</small>
      <p v-if="error" class="field-error">{{ error }}</p>
    </div>
    <footer class="dialog-actions"><button class="secondary-button" type="button" @click="close">取消</button><button class="primary-button" type="button" :disabled="store.busy || Boolean(error)" @click="emit('submit', { name: name.trim(), protocol, baseUrl: baseUrl.trim() })">添加供应商</button></footer>
  </section></div>
</template>
