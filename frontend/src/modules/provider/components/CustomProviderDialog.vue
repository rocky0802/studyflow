<script setup lang="ts">
import { computed, ref } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import type { ApiProtocol } from '../types/provider.types';
const props = defineProps<{ initialName?: string; requestError?: string }>();
const emit = defineEmits<{ close: []; submit: [data: { name: string; protocol: ApiProtocol; baseUrl: string }] }>();
const name = ref(props.initialName || '');
const protocol = ref<ApiProtocol>('openai-chat-completions');
const baseUrl = ref('');
const error = computed(() => name.value.trim() ? '' : '供应商名称不能为空');
</script>
<template>
  <div class="provider-modal-backdrop" @click.self="emit('close')"><section class="provider-dialog custom-dialog" role="dialog" aria-modal="true" aria-labelledby="custom-provider-title">
    <header class="dialog-header"><div><p class="dialog-kicker">CUSTOM PROVIDER</p><h2 id="custom-provider-title">自定义模型供应商</h2></div><button class="dialog-close" type="button" aria-label="关闭" @click="emit('close')"><AppIcon name="plus" :size="18" /></button></header>
    <div class="dialog-form"><p v-if="requestError" class="field-error" role="alert">{{ requestError }}</p><label>供应商名称<input v-model="name" placeholder="例如：公司模型网关" /></label><p v-if="error" class="field-error">{{ error }}</p><label>API 模式<select v-model="protocol"><option value="openai-chat-completions">OpenAI API 兼容</option><option value="openai-responses">OpenAI Responses API 兼容</option><option value="anthropic-messages">Claude Messages API 兼容</option><option value="google-gemini">Google Gemini API 兼容</option></select></label><label>Base URL（可稍后填写）<input v-model="baseUrl" placeholder="https://example.com/v1" /></label></div>
    <footer class="dialog-actions"><button class="secondary-button" type="button" @click="emit('close')">取消</button><button class="primary-button" type="button" :disabled="Boolean(error)" @click="emit('submit', { name: name.trim(), protocol, baseUrl: baseUrl.trim() })">添加供应商</button></footer>
  </section></div>
</template>
