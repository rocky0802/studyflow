<script setup lang="ts">
import { reactive, ref, watch } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import BotStatus from './BotStatus.vue';
import { qqBotApi } from '../api/qq-bot.api';
import type { QQBot } from '../types/qq-bot.types';
const props = defineProps<{ bot: QQBot | null; modelOptions: Array<{ id: string; provider: string; name: string }> }>();
const emit = defineEmits<{ close: []; save: [patch: Partial<QQBot>]; delete: [] }>();
const form = reactive({ name: '', description: '', modelId: '', privateChatEnabled: true, groupChatEnabled: true, mentionRequired: true, systemPrompt: '', autoReconnect: true, timeout: 15 });
const testing = ref(false);
const testMessage = ref('');
const callbackUrl = ref('');
const authStatus = ref('NOT_VERIFIED');
const callbackStatus = ref('NOT_CONFIGURED');
let initial = '';
watch(() => props.bot, bot => {
  if (!bot) return;
  Object.assign(form, { name: bot.name, description: bot.description || '', modelId: bot.modelId || '', privateChatEnabled: bot.privateChatEnabled, groupChatEnabled: bot.groupChatEnabled, mentionRequired: bot.mentionRequired, systemPrompt: '', autoReconnect: true, timeout: 15 });
  initial = JSON.stringify(form);
}, { immediate: true });
function close() { if (JSON.stringify(form) === initial || confirm('确定放弃未保存的机器人配置？')) emit('close'); }
watch(() => props.bot?.id, async id => { if (!id) return; try { const config = await qqBotApi.config(id); callbackUrl.value = config.callbackUrl || ''; authStatus.value = config.authStatus || 'NOT_VERIFIED'; callbackStatus.value = config.callbackStatus || 'NOT_CONFIGURED'; } catch { callbackUrl.value = ''; } }, { immediate: true });
function save() { emit('save', { name: form.name, description: form.description, modelId: form.modelId, privateChatEnabled: form.privateChatEnabled, groupChatEnabled: form.groupChatEnabled, mentionRequired: form.mentionRequired }); }
function removeBot() { if (window.confirm(`确定删除「${props.bot?.name || '该机器人'}」吗？此操作无法撤销。`)) emit('delete'); }
async function runConnectionTest() {
  if (!props.bot || testing.value) return;
  testing.value = true;
  testMessage.value = '';
  try {
    const result = await qqBotApi.testConnection(props.bot.id);
    testMessage.value = result.message || '连接测试成功';
  } catch (error) {
    testMessage.value = error instanceof Error ? error.message : '连接测试失败';
  } finally {
    testing.value = false;
  }
}
</script>
<template><Teleport to="body"><div v-if="bot" v-overlay="close" class="bot-drawer-backdrop"><aside class="bot-config-drawer" role="dialog" aria-modal="true" aria-label="配置机器人"><header class="bot-drawer-head"><div><p class="dialog-kicker">BOT CONFIGURATION</p><h2>配置机器人</h2><BotStatus :status="bot.status" /></div><button class="icon-button" type="button" aria-label="关闭" @click="close"><AppIcon name="close" /></button></header><div class="bot-drawer-body"><section class="drawer-section"><h3>基本信息</h3><label>机器人名称<input v-model="form.name" /></label><label>机器人描述<textarea v-model="form.description" rows="2" /></label><div class="readonly-field"><span>机器人标识</span><code>{{ bot.id }}</code></div></section><section class="drawer-section"><h3>连接设置</h3><div class="readonly-field"><span>接入协议</span><strong>{{ bot.protocol === 'qq-official' ? 'QQ 官方机器人 API' : 'OneBot 11' }}</strong></div><div class="form-grid"><label>连接超时（秒）<input v-model.number="form.timeout" type="number" min="3" max="60" /></label><label class="check-field"><input v-model="form.autoReconnect" type="checkbox" /> 自动重连</label></div><button class="button-secondary" type="button" :disabled="testing" @click="runConnectionTest"><AppIcon name="zap" :size="15" />{{ testing ? '测试中…' : '测试连接' }}</button><p v-if="testMessage" class="form-note">{{ testMessage }}</p></section>
  <section class="drawer-section">
    <h3>AI 模型设置</h3>
    <label>模型名称<select v-model="form.modelId">
      <option value="">跟随默认聊天模型</option>
      <option v-for="model in modelOptions" :key="model.id" :value="model.id">{{ model.provider }} · {{ model.name }}</option>
    </select><small v-if="!modelOptions.length" class="inline-hint">尚无可用模型，请先前往模型服务配置。</small></label>
    <label>系统提示词<textarea v-model="form.systemPrompt" rows="3" placeholder="可选的角色设定" /></label><div class="form-grid"><label>Temperature<input value="0.7" type="number" min="0" max="2" step="0.1" /></label><label>上下文消息<input value="8" type="number" min="0" max="30" /></label></div></section><section class="drawer-section"><h3>消息响应设置</h3><label class="check-field"><input v-model="form.privateChatEnabled" type="checkbox" /> 启用私聊响应</label><label class="check-field"><input v-model="form.groupChatEnabled" type="checkbox" /> 启用群聊响应</label><label class="check-field"><input v-model="form.mentionRequired" type="checkbox" /> 群聊仅在被 @ 时响应</label><p class="form-note"><AppIcon name="lock" :size="15" />私有知识库仅对完成身份绑定且获得授权的用户开放。</p></section><section class="danger-zone"><h3>危险操作</h3><button type="button" class="danger-button" @click="removeBot"><AppIcon name="trash" :size="15" />删除机器人</button></section></div><footer class="bot-drawer-actions"><button class="button-ghost" type="button" @click="close">取消</button><button class="button-primary" type="button" @click="save">保存更改</button></footer></aside></div></Teleport></template>
