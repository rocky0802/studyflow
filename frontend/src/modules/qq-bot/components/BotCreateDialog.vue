<script setup lang="ts">
import { computed, reactive, ref } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import type { BotCreatePayload, BotProtocol } from '../types/qq-bot.types';
import { qqBotApi } from '../api/qq-bot.api';
defineProps<{ open: boolean; modelOptions: Array<{ id: string; provider: string; name: string }> }>();
const emit = defineEmits<{ close: []; save: [payload: BotCreatePayload, done: (error?: unknown) => void] }>();
const step = ref(1);
const testing = ref(false); const saving = ref(false); const saveMessage = ref(''); const testMessage = ref(''); const testSuccess = ref(false);
const form = reactive<BotCreatePayload>({ name: '', description: '', protocol: 'qq-official', appId: '', appSecret: '', environment: 'sandbox', connectionType: 'http', apiUrl: '', wsUrl: '', accessToken: '', modelId: '', systemPrompt: '', replyLanguage: '中文', contextMessages: 8, maxReplyLength: 1200, privateChatEnabled: true, groupChatEnabled: true, mentionRequired: true, capabilities: ['chat', 'knowledge', 'summary'] });
const canNext = computed(() => step.value !== 1 || form.name.trim().length > 0);
const initial = JSON.stringify(form);
function finish() {
  Object.assign(form, JSON.parse(initial));
  step.value = 1; saveMessage.value = ''; testMessage.value = ''; testSuccess.value = false;
  emit('close');
}
function close() {
  if (!saving.value && !testing.value && (JSON.stringify(form) === initial || confirm('确定放弃未保存的机器人配置？'))) finish();
}
async function save() {
  if (saving.value) return;
  saving.value = true;
  saveMessage.value = '';
  try {
    await new Promise<void>((resolve, reject) => {
      emit('save', { ...form }, (error?: unknown) => error ? reject(error) : resolve());
    });
    finish();
  } catch (error) {
    saveMessage.value = error instanceof Error ? error.message : '保存配置失败';
  } finally {
    saving.value = false;
  }
}
function changeProtocol(protocol: BotProtocol) { form.protocol = protocol; }
async function testConnection() { if (form.protocol !== 'qq-official' || testing.value) return; testing.value = true; testMessage.value = ''; try { const result = await qqBotApi.testCredentials(form); testSuccess.value = result.success; testMessage.value = `${result.message}（${result.latencyMs}ms）`; } catch (error) { testSuccess.value = false; testMessage.value = error instanceof Error ? error.message : '连接测试失败'; } finally { testing.value = false; } }
</script>
<template>
  <Teleport to="body"><div v-if="open" v-overlay="close" class="bot-modal-backdrop"><section class="bot-create-dialog" role="dialog" aria-modal="true" aria-labelledby="bot-create-title"><header class="bot-dialog-head"><div><p class="dialog-kicker">NEW QQ BOT</p><h2 id="bot-create-title">添加机器人</h2></div><button class="icon-button" type="button" aria-label="关闭" @click="close"><AppIcon name="close" /></button></header><div class="bot-stepper"><span v-for="item in [1, 2, 3]" :key="item" :class="{ active: step >= item }"><b>{{ item }}</b>{{ item === 1 ? '基本信息' : item === 2 ? '连接配置' : '学习助手' }}</span></div><div class="bot-dialog-body">
    <template v-if="step === 1"><label>机器人名称 <b>*</b><input v-model="form.name" placeholder="例如：小流学习助手" maxlength="40" /></label><label>机器人描述<textarea v-model="form.description" rows="2" placeholder="说明这个机器人适合做什么" /></label><div class="field-label">接入协议</div><div class="protocol-options"><button type="button" :class="{ selected: form.protocol === 'qq-official' }" @click="changeProtocol('qq-official')"><strong>QQ 官方机器人 API</strong><small>推荐，适用于 QQ 开放平台</small></button><button type="button" :class="{ selected: form.protocol === 'onebot11' }" @click="changeProtocol('onebot11')"><strong>OneBot 11 兼容协议</strong><small>适用于已部署的 OneBot 服务</small></button></div></template>
    <template v-else-if="step === 2"><p class="form-note"><AppIcon name="lock" :size="15" />凭证仅通过 StudyFlow 后端提交和保存，浏览器不会建立机器人连接。</p><template v-if="form.protocol === 'qq-official'"><label>App ID<input v-model="form.appId" placeholder="由 QQ 开放平台提供" /></label><label>App Secret<input v-model="form.appSecret" type="password" placeholder="由后端安全保存" /></label><label>运行环境<select v-model="form.environment"><option value="sandbox">沙箱环境</option><option value="production">生产环境</option></select></label><p class="form-note"><AppIcon name="globe" :size="15" />启动后由 StudyFlow 主动连接 QQ 官方 WebSocket，不需要公网 IP 或公网回调地址。</p></template><template v-else><label>连接方式<select v-model="form.connectionType"><option value="http">HTTP API</option><option value="forward-ws">正向 WebSocket</option><option value="reverse-ws">反向 WebSocket</option></select></label><label v-if="form.connectionType === 'http'">HTTP API 地址<input v-model="form.apiUrl" placeholder="http://127.0.0.1:5700" /></label><label v-else-if="form.connectionType === 'forward-ws'">WebSocket 地址<input v-model="form.wsUrl" placeholder="ws://127.0.0.1:6700" /></label><div v-else class="callback-field"><span>反向 WebSocket 接入地址</span><code>保存后由后端生成</code></div><label>Access Token<input v-model="form.accessToken" type="password" placeholder="可选，由后端安全保存" /></label><label>请求超时时间<input value="15000" type="number" min="1000" max="60000" /></label></template><button type="button" class="button-secondary test-button" :disabled="testing || form.protocol !== 'qq-official' || !form.appId || !form.appSecret" @click="testConnection"><AppIcon name="zap" :size="15" />{{ testing ? '连接测试中…' : '连接测试' }}</button><p v-if="testMessage" class="form-note" :class="{ 'test-success': testSuccess, 'test-error': !testSuccess }">{{ testMessage }}</p></template>
    <template v-else><label>AI 模型<select v-model="form.modelId"><option value="">跟随默认聊天模型</option><option v-for="model in modelOptions" :key="model.id" :value="model.id">{{ model.provider }} · {{ model.name }}</option></select><small v-if="!modelOptions.length" class="inline-hint">尚无可用模型，请先前往模型服务配置。</small></label><label>系统提示词<textarea v-model="form.systemPrompt" rows="3" placeholder="你是 StudyFlow 学习助手，请用清晰的步骤回答问题。" /></label><div class="form-grid"><label>默认回复语言<select v-model="form.replyLanguage"><option>中文</option><option>English</option><option>跟随用户</option></select></label><label>上下文消息数量<input v-model.number="form.contextMessages" type="number" min="0" max="30" /></label></div><div class="form-grid"><label>最大回复长度<input v-model.number="form.maxReplyLength" type="number" min="200" max="8000" /></label><label class="check-field"><input v-model="form.mentionRequired" type="checkbox" /> 群聊需要 @ 才响应</label></div><p class="form-note"><AppIcon name="info" :size="15" />保存后机器人处于“未配置”状态，等待后端凭证和连接服务就绪。</p></template>
    <p v-if="saveMessage" class="form-note test-error">{{ saveMessage }}</p>
  </div><footer class="bot-dialog-actions"><button v-if="step > 1" type="button" class="button-secondary" :disabled="saving" @click="step -= 1">上一步</button><span></span><button type="button" class="button-ghost" :disabled="saving" @click="close">取消</button><button v-if="step < 3" type="button" class="button-primary" :disabled="!canNext || saving" @click="step += 1">下一步 <AppIcon name="arrow" :size="15" /></button><button v-else type="button" class="button-primary" :disabled="saving" @click="save">{{ saving ? '保存中…' : '保存配置' }}</button></footer></section></div></Teleport>
</template>
