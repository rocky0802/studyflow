<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue';
import { useRouter } from 'vue-router';
import AppIcon from '@/shared/components/AppIcon.vue';
import ProviderIcon from '../components/ProviderIcon.vue';
import AddProviderDialog from '../components/AddProviderDialog.vue';
import CustomProviderDialog from '../components/CustomProviderDialog.vue';
import ModelConfigDialog from '../components/ModelConfigDialog.vue';
import RemoteModelsDialog from '../components/RemoteModelsDialog.vue';
import { providerPresets } from '../constants/provider-presets';
import { requestUrl, isValidBaseUrl } from '../utils/api-url';
import { useProviderStore } from '../stores/provider.store';
import type { ModelConfig } from '../types/provider.types';
import '../styles/provider.css';

const store = useProviderStore();
const router = useRouter();
const search = ref('');
const modelSearch = ref('');
const showAdd = ref(false);
const showCustom = ref(false);
const showRemote = ref(false);
watch(() => store.selectedProviderId, () => { apiKeyDraft.value = ''; showApiKey.value = false; showRemote.value = false; });
const editingModel = ref<ModelConfig | undefined>();
const showAdvanced = ref(false);
const showApiKey = ref(false);
const apiKeyDraft = ref('');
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
function importClipboard() { importNotice.value = '请主动粘贴 JSON 配置，剪贴板内容尚未读取。'; showAdd.value = false; window.setTimeout(() => { importNotice.value = ''; }, 2800); }
function onKeydown(event: KeyboardEvent) { if (event.key === 'Escape') { showAdd.value = false; showCustom.value = false; editingModel.value = undefined; } }
onMounted(() => window.addEventListener('keydown', onKeydown));
onUnmounted(() => window.removeEventListener('keydown', onKeydown));
</script>

<template>
  <div v-if="store.error" class="provider-notice" role="alert">{{ store.error }} <button class="secondary-button" @click="store.initialize">重试加载</button></div>
  <div class="provider-page">
    <section class="provider-sidebar">
      <div class="provider-sidebar-head"><div><p>MODEL SERVICES</p><h2>模型服务</h2></div><span>{{ store.providers.length }}</span></div>
      <div class="provider-search"><AppIcon name="search" :size="15" /><input v-model="search" type="search" placeholder="搜索供应商" /></div>
      <div class="provider-list"><button v-for="provider in filteredProviders" :key="provider.id" class="provider-list-item" :class="{ active: provider.id === store.selectedProviderId }" type="button" @click="store.selectedProviderId = provider.id"><ProviderIcon :text="provider.logo" /><span><strong>{{ provider.name }}</strong><small><i :class="{ on: provider.enabled }"></i>{{ provider.enabled ? '已启用' : '已停用' }} · {{ provider.apiKeyConfigured ? '已配置密钥' : '未配置' }}</small></span><AppIcon name="chevron" :size="14" /></button><div v-if="!filteredProviders.length" class="provider-empty">没有匹配的供应商</div></div>
      <button class="add-provider-button" type="button" @click="showAdd = true"><AppIcon name="plus" :size="16" /> 添加模型供应商</button>
    </section>

    <section v-if="store.selectedProvider" class="provider-detail">
      <header class="provider-detail-head"><div class="detail-brand"><ProviderIcon :text="store.selectedProvider.logo" /><div><div class="detail-title-line"><h1>{{ store.selectedProvider.name }}</h1><span class="demo-badge">后端持久化配置</span></div><p>{{ currentPreset?.description || '自定义 OpenAI 兼容模型服务。' }}</p><a v-if="currentPreset?.docs" :href="currentPreset.docs" target="_blank" rel="noreferrer">API 文档 <AppIcon name="external" :size="13" /></a></div></div><label class="switch-label">{{ store.selectedProvider.enabled ? '已启用' : '已停用' }}<button class="switch" type="button" role="switch" :aria-checked="store.selectedProvider.enabled" @click="store.updateProvider({ enabled: !store.selectedProvider.enabled })"><i></i></button></label></header>
      <div v-if="importNotice" class="provider-notice"><AppIcon name="info" :size="15" />{{ importNotice }}</div>
      <div class="provider-sections">
        <section class="provider-section"><header><div><h2>API 连接配置</h2><p>密钥只应通过后端安全接口保存，前端不会持久化完整密钥。</p></div><span class="protocol-badge">{{ store.selectedProvider.protocol }}</span></header><div class="connection-form"><label>API Key<div class="secret-input"><input v-model="apiKeyDraft" :type="showApiKey ? 'text' : 'password'" autocomplete="off" placeholder="输入新的 API Key" /><button type="button" @click="showApiKey = !showApiKey">{{ showApiKey ? '隐藏' : '显示' }}</button></div><small v-if="store.selectedProvider.apiKeyConfigured">已配置：{{ store.selectedProvider.maskedApiKey }} · 输入新值可更新</small><small v-else>尚未配置 API Key</small></label><label>Base URL<div class="url-input"><input v-model="store.selectedProvider.baseUrl" :disabled="store.busy" @change="store.updateProvider({ baseUrl: store.selectedProvider.baseUrl })" placeholder="https://api.example.com/v1" /><button type="button" @click="store.updateProvider({ baseUrl: currentPreset?.baseUrl || '' })">恢复默认</button></div><small v-if="urlError" class="field-error">{{ urlError }}</small></label><div class="request-preview"><span>请求地址预览</span><code>{{ requestUrl(store.selectedProvider.baseUrl, store.selectedProvider.protocol) || '填写 Base URL 后显示' }}</code></div><div class="connection-actions"><button class="secondary-button" type="button" :disabled="!apiKeyDraft.trim() || store.busy" @click="saveSecret">保存密钥</button><button class="secondary-button" type="button" :disabled="store.testState === 'testing'" @click="store.testSelectedProvider">{{ store.testState === 'testing' ? '检查中...' : '检查连接' }}</button><span v-if="store.lastTest" class="test-result" :class="{ failed: !store.lastTest.success }">{{ store.lastTest.message }}</span></div></div></section>

        <section class="provider-section model-section"><header><div><h2>模型列表 <span>{{ store.selectedModels.length }}</span></h2><p>可手动添加或发现远程模型，发现不代表推理已通过测试。</p></div><div class="model-actions"><div class="model-search"><AppIcon name="search" :size="14" /><input v-model="modelSearch" placeholder="搜索模型" /></div><button class="secondary-button" type="button" @click="editingModel = undefined; editingModel = {} as ModelConfig">新建模型</button><button class="secondary-button" type="button" :disabled="store.busy" @click="discover">获取模型</button></div></header><div class="model-list"><div v-if="!visibleModels.length" class="model-empty"><AppIcon name="layers" :size="22" /><strong>还没有模型配置</strong><span>添加模型后，它会出现在聊天和其他学习模块的选择器中。</span></div><div v-for="model in visibleModels" :key="model.id" class="model-row"><div class="model-main"><span class="model-kind">{{ model.types[0]?.toUpperCase() }}</span><span><strong>{{ model.displayName }}</strong><small>{{ model.modelId }}</small></span></div><div class="capability-list"><span v-for="capability in model.capabilities.slice(0, 4)" :key="capability" :title="capability">{{ capability === 'vision' ? '视觉' : capability === 'reasoning' ? '推理' : capability === 'tool-calling' ? '工具' : capability === 'streaming' ? '流式' : capability }}</span></div><span class="model-context">{{ model.contextWindow ? `${Math.round(model.contextWindow / 1000)}K` : '未设置' }}</span><span class="model-state" :class="{ off: !model.enabled }">{{ model.enabled ? '启用' : '停用' }}</span><button class="row-icon" type="button" aria-label="测试模型" :disabled="store.busy" @click="store.testModel(model.id)"><AppIcon name="play" :size="15" /></button><button class="row-icon" type="button" aria-label="编辑模型" @click="editingModel = model"><AppIcon name="settings" :size="15" /></button><button class="row-icon danger" type="button" aria-label="删除模型" @click="editingModel = model; deleteTarget = 'model'"><AppIcon name="trash" :size="15" /></button></div></div></section>

        <details class="advanced-section" :open="showAdvanced" @toggle="showAdvanced = !showAdvanced"><summary><span><strong>高级请求配置</strong><small>超时由后端执行；不自动重试生成请求，接口路径由协议确定</small></span><AppIcon name="chevron" :size="15" /></summary><div class="advanced-grid"><label>请求超时时间<input v-model.number="store.selectedProvider.timeoutMs" :disabled="store.busy" @change="store.updateProvider({ timeoutMs: store.selectedProvider.timeoutMs })" type="number" min="1000" step="1000" /> ms</label><label>最大重试次数<input type="number" value="0" disabled /></label><label>对话接口路径<input disabled :value="requestUrl(store.selectedProvider.baseUrl, store.selectedProvider.protocol).replace(store.selectedProvider.baseUrl, '')" placeholder="按协议生成" /></label></div></details>
        <button class="delete-provider-button" type="button" @click="deleteTarget = 'provider'"><AppIcon name="trash" :size="15" /> 删除该供应商配置</button>
      </div>
    </section>
    <section v-else class="provider-no-selection"><AppIcon name="layers" :size="26" /><h2>添加一个模型供应商</h2><p>统一管理你的 AI 模型连接和模型配置。</p><button class="primary-button" type="button" @click="showAdd = true">添加模型供应商</button></section>

    <RemoteModelsDialog v-if="showRemote" @close="showRemote = false" />
    <AddProviderDialog v-if="showAdd" :request-error="store.error" @close="showAdd = false" @select="addPreset" @custom="showAdd = false; showCustom = true" @import="importClipboard" />
    <CustomProviderDialog v-if="showCustom" :request-error="store.error" @close="showCustom = false" @submit="createCustom" />
    <ModelConfigDialog v-if="editingModel && deleteTarget !== 'model'" :request-error="store.error" :model="editingModel.id ? editingModel : undefined" @close="editingModel = undefined" @submit="saveModel" />
    <div v-if="deleteTarget" class="provider-modal-backdrop" @click.self="deleteTarget = null"><section class="provider-dialog confirm-dialog"><div class="confirm-icon"><AppIcon name="trash" :size="19" /></div><h2>{{ deleteTarget === 'provider' ? '删除供应商配置？' : '删除模型配置？' }}</h2><p>此操作只删除后端持久化配置，不会删除历史聊天记录。真实后端接入后将提示引用关系。</p><div class="dialog-actions"><button class="secondary-button" type="button" @click="deleteTarget = null">取消</button><button class="danger-button" type="button" @click="removeConfirmed">确认删除</button></div></section></div>
  </div>
</template>
