<script setup lang="ts">
import { formatBusinessTime } from '../../../shared/utils/businessTime';
import { chatApi, probeLabels } from '@/modules/chat/api/chat.api';
import { computed, onMounted, ref, watch } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import ProviderIcon from '../components/ProviderIcon.vue';
import AddProviderDialog from '../components/AddProviderDialog.vue';
import CustomProviderDialog from '../components/CustomProviderDialog.vue';
import ModelConfigDialog from '../components/ModelConfigDialog.vue';
import RemoteModelsDialog from '../components/RemoteModelsDialog.vue';
import ImageTestDialog from '../components/ImageTestDialog.vue';
import ReasoningTestDialog from '../components/ReasoningTestDialog.vue';
import OcrTestDialog from '../components/OcrTestDialog.vue';
import { capabilityLabels, protocols, supports } from '../utils/routing';
import { providerPresets } from '../constants/provider-presets';
import { requestUrl, isValidBaseUrl } from '../utils/api-url';
import { useProviderStore } from '../stores/provider.store';
import type { ModelConfig, ProviderRequestSettings } from '../types/provider.types';
import '../styles/provider.css';

const store = useProviderStore();
const search = ref('');
const modelSearch = ref('');
const showAdd = ref(false);
const showCustom = ref(false);
const showRemote = ref(false);
watch(() => store.selectedProviderId, () => { apiKeyDraft.value = ''; showApiKey.value = false; showRemote.value = false; });
const editingModel = ref<ModelConfig | undefined>();
const testing = ref<ModelConfig>();
const reasoningTest = ref<ModelConfig>();
const ocrTest = ref<ModelConfig>();
const canTestOcr = (model: ModelConfig) => Boolean(model.routing?.capabilities.some(c => ['OCR', 'VISION', 'IMAGE_INPUT'].includes(c))
  && model.routing.supportedProtocols.includes('OPENAI_CHAT_COMPLETIONS'));
const probes = ref<Record<string,string>>({});
const probing = ref('');
let probeRevision = 0;
watch(() => store.models, async models => {
  const revision = ++probeRevision;
  probes.value = {};
  if (!models.some(m => supports(m,'chat'))) return;
  try {
    const statuses = await chatApi.probes();
    if (revision === probeRevision) probes.value = statuses;
  } catch {
    if (revision === probeRevision) probes.value = Object.fromEntries(models.map(m => [m.id,'测试记录读取失败']));
  }
}, { immediate:true });
async function probeModel(id:string) {
  if (probing.value) return;
  const revision = probeRevision;
  probing.value = id;
  try {
    const result = await chatApi.probe(id);
    if (revision === probeRevision) probes.value[id] = (probeLabels[result.status] || result.status) + (result.traceId ? ` · Trace ${result.traceId}` : '');
  } catch (error) {
    if (revision === probeRevision) probes.value[id] = (error as Error).message;
  } finally { probing.value = ''; }
}
const states:Record<string,string> = { UNCONFIGURED:'待配置',UNTESTED:'待测试',SUCCESS:'测试成功',FAILED:'测试失败',UNSUPPORTED:'暂不支持' };
const headerNames=['OpenAI-Organization','OpenAI-Project','X-Client-Name'];
function updateHeader(name:string,event:Event) {
  const headers={...store.selectedProvider?.defaultHeaders};
  const value=(event.target as HTMLInputElement).value.trim();
  if(value) headers[name]=value; else delete headers[name];
  void store.updateProvider({defaultHeaders:headers});
}
function test(model:ModelConfig) {
  if(canTestOcr(model)) ocrTest.value=model;
  else if(supports(model,'generate') || supports(model,'edit')) testing.value=model;
  else void store.testModel(model.id);
}
const showAdvanced = ref(false);
const showApiKey = ref(false);
const apiKeyDraft = ref('');
const requestDraft = ref<ProviderRequestSettings>();
const requestDirty = computed(() => JSON.stringify(requestDraft.value) !== JSON.stringify(store.selectedProvider?.requestSettings));
const defaultRequestSettings: ProviderRequestSettings = { testTimeoutMs:30000,testMaxRetries:2,testTotalTimeoutMs:100000,textFirstTokenTimeoutMs:120000,reasoningFirstTokenTimeoutMs:180000,streamIdleTimeoutMs:120000,textTotalTimeoutMs:600000,imageTotalTimeoutMs:300000,generationMaxRetries:0,retryInitialDelayMs:1000,retryMaxDelayMs:10000 };
watch(() => store.selectedProvider, (p, previous) => {
  if (p && previous?.id === p.id && JSON.stringify(requestDraft.value) !== JSON.stringify(previous.requestSettings)) return;
  requestDraft.value = { ...(p?.requestSettings || defaultRequestSettings) };
}, { immediate:true });
const importNotice = ref('');
const deleteTarget = ref<'provider' | 'model' | null>(null);
const filteredProviders = computed(() => store.providers.filter(provider => provider.name.toLowerCase().includes(search.value.trim().toLowerCase())));
const visibleModels = computed(() => store.selectedModels.filter(model => `${model.displayName} ${model.modelId}`.toLowerCase().includes(modelSearch.value.trim().toLowerCase())));
const currentPreset = computed(() => providerPresets.find(preset => preset.id === store.selectedProvider?.presetId));
const urlError = computed(() => store.selectedProvider && !isValidBaseUrl(store.selectedProvider.baseUrl) ? '请输入有效的 http 或 https 地址' : '');

async function addPreset(id: string) { if (await store.addPreset(id)) showAdd.value = false; }
async function createCustom(data: { name: string; protocol: ModelConfig['types'] extends never[] ? never : 'openai-chat-completions' | 'openai-responses' | 'anthropic-messages' | 'google-gemini'; baseUrl: string }) { if (await store.addCustom(data.name, data.protocol, data.baseUrl)) showCustom.value = false; }
async function saveSecret() { if (!apiKeyDraft.value.trim()) return; if (await store.saveSecret(apiKeyDraft.value.trim())) { apiKeyDraft.value = ''; showApiKey.value = false; importNotice.value = '密钥已由后端加密保存。'; } }
async function saveModel(data: Omit<ModelConfig, 'id' | 'providerId' | 'createdAt' | 'updatedAt'>) { const ok = editingModel.value?.id ? await store.updateModel(editingModel.value.id, data) : await store.addModel(data); if (ok) editingModel.value = undefined; }
async function removeConfirmed() { const ok = deleteTarget.value === 'provider' && store.selectedProvider ? await store.removeProvider(store.selectedProvider.id) : editingModel.value ? await store.removeModel(editingModel.value.id) : false; if (ok) { deleteTarget.value = null; editingModel.value = undefined; } }
async function discover() { if (await store.discover()) showRemote.value = true; }
async function saveRequestSettings() { if (!requestDraft.value) return; await store.updateProvider({requestSettings:{...requestDraft.value}}); }
type TimedSetting = 'testTimeoutMs'|'testTotalTimeoutMs'|'textFirstTokenTimeoutMs'|'reasoningFirstTokenTimeoutMs'|'streamIdleTimeoutMs'|'textTotalTimeoutMs'|'imageTotalTimeoutMs';
function secondsValue(key:TimedSetting) { return Math.round((requestDraft.value?.[key] || 0) / 1000); }
function setSeconds(key:TimedSetting,event:Event) { if (requestDraft.value) requestDraft.value[key]=Math.max(1,Number((event.target as HTMLInputElement).value)||1)*1000; }
function importClipboard() { importNotice.value = '请主动粘贴 JSON 配置，剪贴板内容尚未读取。'; showAdd.value = false; window.setTimeout(() => { importNotice.value = ''; }, 2800); }
function closeDelete() { if (!store.busy) { if (deleteTarget.value === 'model') editingModel.value = undefined; deleteTarget.value = null; } }
onMounted(() => { void store.initialize(); });
</script>

<template>
  <div v-if="store.loading" class="provider-notice" role="status">{{ store.providers.length ? '正在刷新模型配置…' : '正在加载模型服务…' }}</div>
  <div v-if="store.error" class="provider-notice" role="alert">{{ store.error }} <button class="secondary-button" @click="store.initialize">重试加载</button></div>
  <div class="provider-page">
    <section class="provider-sidebar">
      <div class="provider-sidebar-head"><div><p>MODEL SERVICES</p><h2>模型服务</h2></div><span>{{ store.providers.length }}</span></div>
      <div class="provider-search"><AppIcon name="search" :size="15" /><input v-model="search" type="search" placeholder="搜索供应商" /></div>
      <div class="provider-list">
<button v-for="provider in filteredProviders" :key="provider.id" class="provider-list-item" :class="{ active: provider.id === store.selectedProviderId }" type="button" @click="store.selectedProviderId = provider.id">
<ProviderIcon :text="provider.logo" />
<span>
<strong>{{ provider.name }}</strong>
<small>
<i :class="{ on: provider.enabled }">
</i>{{ provider.enabled ? '已启用' : '已停用' }} · {{ provider.apiKeyConfigured ? '已配置密钥' : '未配置' }}</small>
</span>
<AppIcon name="chevron" :size="14" />
</button>
<div v-if="!filteredProviders.length" class="provider-empty">没有匹配的供应商</div>
</div>
      <button class="add-provider-button" type="button" @click="showAdd = true"><AppIcon name="plus" :size="16" /> 添加模型供应商</button>
    </section>

    <section v-if="store.selectedProvider" class="provider-detail">
      <header class="provider-detail-head">
<div class="detail-brand">
<ProviderIcon :text="store.selectedProvider.logo" />
<div>
<div class="detail-title-line">
<h1>{{ store.selectedProvider.name }}</h1>
<span class="demo-badge">后端持久化配置</span>
</div>
<p>{{ currentPreset?.description || '自定义 OpenAI 兼容模型服务。' }}</p>
<a v-if="currentPreset?.docs" :href="currentPreset.docs" target="_blank" rel="noreferrer">API 文档 <AppIcon name="external" :size="13" />
</a>
</div>
</div>
<label class="switch-label">{{ store.selectedProvider.enabled ? '已启用' : '已停用' }}<button class="switch" type="button" role="switch" :aria-checked="store.selectedProvider.enabled" @click="store.updateProvider({ enabled: !store.selectedProvider.enabled })">
<i>
</i>
</button>
</label>
</header>
      <div v-if="importNotice" class="provider-notice"><AppIcon name="info" :size="15" />{{ importNotice }}</div>
      <div class="provider-sections">
        <section class="provider-section">
<header>
<div>
<h2>API 连接配置</h2>
<p>密钥只应通过后端安全接口保存，前端不会持久化完整密钥。</p>
</div>
<span class="protocol-badge">新建对话模型默认：{{ store.selectedProvider.protocol }}</span>
</header>
<div class="connection-form">
<label>API Key<div class="secret-input">
<input v-model="apiKeyDraft" :type="showApiKey ? 'text' : 'password'" autocomplete="off" placeholder="输入新的 API Key" />
<button type="button" @click="showApiKey = !showApiKey">{{ showApiKey ? '隐藏' : '显示' }}</button>
</div>
<small v-if="store.selectedProvider.apiKeyConfigured">已配置：{{ store.selectedProvider.maskedApiKey }} · 输入新值可更新</small>
<small v-else>尚未配置 API Key</small>
</label>
<label>Base URL<div class="url-input">
<input v-model="store.selectedProvider.baseUrl" :disabled="store.busy" @change="store.updateProvider({ baseUrl: store.selectedProvider.baseUrl })" placeholder="https://api.example.com/v1" />
<button type="button" @click="store.updateProvider({ baseUrl: currentPreset?.baseUrl || '' })">恢复默认</button>
</div>
<small v-if="urlError" class="field-error">{{ urlError }}</small>
</label>
<div class="request-preview">
<span>默认协议请求预览</span>
<code>{{ requestUrl(store.selectedProvider.baseUrl, store.selectedProvider.protocol) || '填写 Base URL 后显示' }}</code>
</div>
<div class="connection-actions">
<button class="secondary-button" type="button" :disabled="!apiKeyDraft.trim() || store.busy" @click="saveSecret">保存密钥</button>
<button class="secondary-button" type="button" :disabled="store.testState === 'testing'" @click="store.testSelectedProvider">{{ store.testState === 'testing' ? '检查中...' : '检查连接' }}</button>
<span v-if="store.lastTest" class="test-result" :class="{ failed: !store.lastTest.success }">{{ store.lastTest.message }}</span>
</div>
</div>
</section>

        <section class="provider-section model-section">
<header>
<div>
<h2>模型列表 <span>{{ store.selectedModels.length }}</span>
</h2>
<p>可手动添加或发现远程模型，发现不代表推理已通过测试。</p>
</div>
<div class="model-actions">
<div class="model-search">
<AppIcon name="search" :size="14" />
<input v-model="modelSearch" placeholder="搜索模型" />
</div>
<button class="secondary-button" type="button" @click="editingModel = undefined; editingModel = {} as ModelConfig">新建模型</button>
<button class="secondary-button" type="button" :disabled="store.busy" @click="discover">获取模型</button>
</div>
</header>
<div class="model-list">
<div v-if="!visibleModels.length" class="model-empty">
<AppIcon name="layers" :size="22" />
<strong>还没有模型配置</strong>
<span>添加模型后，它会出现在聊天和其他学习模块的选择器中。</span>
</div>
<div v-for="model in visibleModels" :key="model.id" class="model-row">
<div class="model-main">
<span class="model-kind"><AppIcon :name="model.types[0]==='image' ? 'image' : model.types[0]==='chat' ? 'message' : 'layers'" :size="16" /></span>
<span>
<strong>{{ model.displayName }}</strong>
<small>{{ model.types[0]?.toUpperCase() }} · {{ model.modelId }}</small>
<small>{{ model.routing?.supportedProtocols.map(p=>protocols[p] || p).join(' / ') || '未配置协议' }}</small>
<small v-if="supports(model,'chat')" class="probe-status">
  <button type="button" :disabled="!!probing || !model.enabled" @click.stop="probeModel(model.id)">{{ probing===model.id?'测试中…':'测试工具调用' }}</button>
  最多两次请求，可能计费 · {{ probeLabels[probes[model.id]] || probes[model.id] || '尚未测试' }}
</small>
<small v-if="supports(model,'chat')" class="probe-status">
  <button type="button" @click.stop="reasoningTest=model">思考能力测试</button>
  {{ model.probeStatus ? ({COMPLETED:'已测',FAILED:'失败',CANCELLED:'已取消',RUNNING:'测试中'})[model.probeStatus] : '待验证' }}
  {{ model.probeStartedAt ? formatBusinessTime(model.probeStartedAt) : '' }}
</small>
<small v-if="canTestOcr(model)" class="probe-status">
  <button type="button" @click.stop="ocrTest=model">OCR 专项测试</button>
  独立验证识别模式和语言
</small>
</span>
</div>
<div class="capability-list">
<span v-for="capability in model.routing?.capabilities" :key="capability" :title="capability">{{ capabilityLabels[capability] || capability }}</span>
</div>
<span class="model-context" :title="[model.lastTestAt && formatBusinessTime(model.lastTestAt),model.lastTestError].filter(Boolean).join(' · ')">{{ store.testingModelId===model.id ? '正在测试…' : states[model.testStatus || ''] || '待配置' }}</span>
<span class="model-state" :class="{ off: !model.enabled }">{{ model.enabled ? '启用' : '停用' }}</span>
<button class="row-icon" type="button" aria-label="测试模型" :disabled="store.busy || !store.selectedProvider.enabled || !model.enabled || ['UNSUPPORTED','UNCONFIGURED'].includes(model.testStatus || '')" @click="test(model)">
<AppIcon :name="store.testingModelId===model.id ? 'refresh' : 'play'" :size="15" />
</button>
<button class="row-icon" type="button" aria-label="编辑模型" @click="editingModel = model">
<AppIcon name="settings" :size="15" />
</button>
<button class="row-icon danger" type="button" aria-label="删除模型" @click="editingModel = model; deleteTarget = 'model'">
<AppIcon name="trash" :size="15" />
</button>
</div>
</div>
</section>

        <details class="advanced-section" :open="showAdvanced" @toggle="showAdvanced = ($event.target as HTMLDetailsElement).open">
<summary>
<span>
<strong>高级请求配置</strong>
<small>超时由后端执行；不自动重试生成请求，接口路径由协议确定</small>
</span>
<AppIcon name="chevron" :size="15" />
</summary>
<div class="advanced-grid">
<label>请求超时时间<input v-model.number="store.selectedProvider.timeoutMs" :disabled="store.busy" @change="store.updateProvider({ timeoutMs: store.selectedProvider.timeoutMs })" type="number" min="1000" step="1000" /> ms</label>
<label>模型测试单次超时<input :value="secondsValue('testTimeoutMs')" type="number" min="1" max="180" step="1" @input="setSeconds('testTimeoutMs',$event)" /> 秒</label>
<label>模型测试重试次数<input v-model.number="requestDraft!.testMaxRetries" type="number" min="0" max="5" /></label>
<label>模型测试总时限<input :value="secondsValue('testTotalTimeoutMs')" type="number" min="1" max="600" step="1" @input="setSeconds('testTotalTimeoutMs',$event)" /> 秒</label>
<label>文本首 token 时限<input :value="secondsValue('textFirstTokenTimeoutMs')" type="number" min="1" max="600" step="1" @input="setSeconds('textFirstTokenTimeoutMs',$event)" /> 秒</label>
<label>推理首 token 时限<input :value="secondsValue('reasoningFirstTokenTimeoutMs')" type="number" min="1" max="600" step="1" @input="setSeconds('reasoningFirstTokenTimeoutMs',$event)" /> 秒</label>
<label>流式空闲时限<input :value="secondsValue('streamIdleTimeoutMs')" type="number" min="1" max="600" step="1" @input="setSeconds('streamIdleTimeoutMs',$event)" /> 秒</label>
<label>文本请求总时限<input :value="secondsValue('textTotalTimeoutMs')" type="number" min="1" max="1800" step="1" @input="setSeconds('textTotalTimeoutMs',$event)" /> 秒</label>
<label>图片请求总时限<input :value="secondsValue('imageTotalTimeoutMs')" type="number" min="1" max="1800" step="1" @input="setSeconds('imageTotalTimeoutMs',$event)" /> 秒</label>
<label>正式生成重试次数<input v-model.number="requestDraft!.generationMaxRetries" type="number" min="0" max="3" /></label>
<label>重试初始退避<input v-model.number="requestDraft!.retryInitialDelayMs" type="number" min="100" max="30000" step="100" /> ms</label>
<label>重试最大退避<input v-model.number="requestDraft!.retryMaxDelayMs" type="number" min="100" max="120000" step="100" /> ms</label>
<label>新建对话模型默认协议<select v-model="store.selectedProvider.protocol" :disabled="store.busy" @change="store.updateProvider({ protocol:store.selectedProvider.protocol })"><option>openai-chat-completions</option><option>openai-responses</option><option value="anthropic-messages">Anthropic（暂不支持）</option><option value="google-gemini">Google（暂不支持）</option></select>
</label>
<label v-for="name in headerNames" :key="name">{{ name }}<input :value="store.selectedProvider.defaultHeaders?.[name]" maxlength="128" placeholder="可选，勿填密钥" :disabled="store.busy" @change="updateHeader(name,$event)" /></label>
<div class="request-actions"><button class="secondary-button" type="button" :disabled="store.busy || !requestDirty" @click="saveRequestSettings">保存请求配置</button><button class="secondary-button" type="button" :disabled="store.busy" @click="requestDraft={...defaultRequestSettings}">恢复默认</button><span v-if="requestDirty">有未保存的请求配置</span></div>
</div>
</details>
        <button class="delete-provider-button" type="button" @click="deleteTarget = 'provider'"><AppIcon name="trash" :size="15" /> 删除该供应商配置</button>
      </div>
    </section>
    <section v-else class="provider-no-selection"><AppIcon name="layers" :size="26" /><h2>添加一个模型供应商</h2><p>统一管理你的 AI 模型连接和模型配置。</p><button class="primary-button" type="button" @click="showAdd = true">添加模型供应商</button></section>

    <RemoteModelsDialog v-if="showRemote" @close="showRemote = false" />
    <ImageTestDialog v-if="testing" :model="testing" @close="testing=undefined;store.initialize()" />
    <ReasoningTestDialog v-if="reasoningTest" :model="reasoningTest" @close="reasoningTest=undefined" />
    <OcrTestDialog v-if="ocrTest" :model="ocrTest" @close="ocrTest=undefined" />
    <AddProviderDialog v-if="showAdd" :request-error="store.error" @close="showAdd = false" @select="addPreset" @custom="showAdd = false; showCustom = true" @import="importClipboard" />
    <CustomProviderDialog v-if="showCustom" :request-error="store.error" @close="showCustom = false" @submit="createCustom" />
    <ModelConfigDialog v-if="editingModel && deleteTarget !== 'model'" :request-error="store.error" :model="editingModel.id ? editingModel : undefined" @close="editingModel = undefined" @submit="saveModel" />
    <div v-if="deleteTarget" v-overlay="closeDelete" class="provider-modal-backdrop"><section class="provider-dialog confirm-dialog" role="dialog" aria-modal="true" aria-labelledby="provider-delete-title"><div class="confirm-icon"><AppIcon name="trash" :size="19" /></div><h2 id="provider-delete-title">{{ deleteTarget === 'provider' ? '删除供应商配置？' : '删除模型配置？' }}</h2><p>此操作只删除后端持久化配置，不会删除历史聊天记录。</p><div class="dialog-actions"><button class="secondary-button" type="button" :disabled="store.busy" @click="closeDelete">取消</button><button class="danger-button" type="button" :disabled="store.busy" @click="removeConfirmed">确认删除</button></div></section></div>
  </div>
</template>
<style scoped>
.model-main .probe-status{white-space:normal;overflow-wrap:anywhere}.probe-status button{color:var(--accent);padding:0 4px 0 0;font:inherit;cursor:pointer}
.model-list .model-row{grid-template-columns:minmax(148px,1fr) minmax(125px,1fr) 64px 36px repeat(3,28px);padding:12px 0}.advanced-grid select{background:var(--surface);color:var(--text);border:1px solid var(--line);padding:7px;border-radius:7px;max-width:100%}
@media(max-width:1150px){.model-list .model-row{grid-template-columns:minmax(0,1fr) auto repeat(3,28px)}.model-row .model-main,.model-row .capability-list{grid-column:1/-1;display:flex}.model-row .model-context,.model-row .model-state{display:block}}
</style>
