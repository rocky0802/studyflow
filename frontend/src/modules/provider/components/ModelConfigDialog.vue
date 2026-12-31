<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import type { ModelConfig, ModelRouting, ModelType } from '../types/provider.types';
import { capabilityLabels, cleanParameters, effortLabels, protocols, publicCapabilities, required, routeFor, typeProtocols } from '../utils/routing';
import { requestUrl } from '../utils/api-url';
import { useProviderStore } from '../stores/provider.store';
import ImageParametersForm from './ImageParametersForm.vue';

const props = defineProps<{ model?: ModelConfig; requestError?: string }>();
const emit = defineEmits<{ close: []; submit: [data: Omit<ModelConfig, 'id' | 'providerId' | 'createdAt' | 'updatedAt'>] }>();
const store = useProviderStore();
const original = props.model;
const type = ref<ModelType>(original?.types[0] || 'unknown');
const form = reactive({ modelId:original?.modelId || '',displayName:original?.displayName || '', enabled:original?.enabled ?? true,
  isDefault:original?.isDefault ?? false,defaultImage:original?.defaultImage ?? false });
const defaults = () => routeFor(type.value,store.selectedProvider?.protocol);
const route = ref<ModelRouting>(original?.routing ? JSON.parse(JSON.stringify(original.routing)) : defaults());
const snapshot = () => JSON.stringify([form, type.value, route.value]);
const reasoning=computed(()=>chat.value && route.value.capabilities.includes('REASONING'));
const efforts=['none','low','medium','high','xhigh'];
const chat = computed(() => route.value.supportedProtocols.some(p => ['OPENAI_CHAT_COMPLETIONS','OPENAI_RESPONSES'].includes(p)));
const image = computed(() => route.value.supportedProtocols.some(p => p.startsWith('OPENAI_IMAGE_')));
const mandatory = computed(() => new Set(route.value.supportedProtocols.flatMap(key => required[key] || [])));
const preview = computed(() => requestUrl(store.selectedProvider?.baseUrl || '',route.value.defaultProtocol || '',route.value.endpointOverride));
function toggle(key:string) {
  const r=route.value;
  const before=mandatory.value;
  r.supportedProtocols=r.supportedProtocols.includes(key) ? r.supportedProtocols.filter(p=>p!==key) : [...r.supportedProtocols,key];
  if(!r.defaultProtocol || !r.supportedProtocols.includes(r.defaultProtocol)) r.defaultProtocol=r.supportedProtocols[0] || null;
  r.capabilities=[...new Set([...r.capabilities.filter(c=>!before.has(c)), ...mandatory.value])];
}
function normalizeRoute(r:ModelRouting) {
  r.supportedProtocols=r.supportedProtocols.filter(key=>Boolean(required[key]));
  const mustHave=new Set(r.supportedProtocols.flatMap(key=>required[key] || []));
  r.capabilities=[...new Set([...r.capabilities,...mustHave])];
  if(!r.defaultProtocol || !r.supportedProtocols.includes(r.defaultProtocol)) r.defaultProtocol=r.supportedProtocols[0] || null;
  return r;
}
normalizeRoute(route.value);
watch(()=>route.value.reasoningParameter,parameter=>{
  const r=route.value;
  r.reasoningEfforts=parameter ? (r.reasoningEfforts ?? []).filter(level=>level!=='medium'||parameter!=='DEEPSEEK_THINKING') : [];
},{immediate:true});
const initial = snapshot();
function close() { if (!store.busy && (snapshot() === initial || confirm('确定放弃未保存的模型配置？'))) emit('close'); }
watch(()=>route.value.defaultProtocol,()=>{
  route.value.reasoningParameter=undefined;
  route.value.reasoningSummary=false;
});
function submit() {
  const r=route.value;
  const routing:ModelRouting={supportedProtocols:r.supportedProtocols,defaultProtocol:r.defaultProtocol,capabilities:r.capabilities,
    reasoningEfforts:reasoning.value ? r.reasoningEfforts || [] : [],defaultEffort:reasoning.value && r.reasoningEfforts?.includes(r.defaultEffort || '') ? r.defaultEffort : undefined,
    reasoningSummary:reasoning.value && r.defaultProtocol==='OPENAI_RESPONSES' && !!r.reasoningSummary,
    reasoningParameter:reasoning.value ? r.reasoningParameter : undefined,
    defaultParameters:image.value ? cleanParameters(r.defaultParameters) : {},endpointOverride:r.endpointOverride?.trim() || undefined,
    requestTimeout:r.requestTimeout || undefined,maxReferences:r.supportedProtocols.includes('OPENAI_IMAGE_EDITS') ? r.maxReferences || 1 : undefined};
  emit('submit',{ ...form, modelId:form.modelId.trim(), displayName:form.displayName.trim(), types:[type.value], routing,
    capabilities:publicCapabilities(r), defaultImage:image.value && form.enabled && form.defaultImage, isDefault:chat.value && form.enabled && form.isDefault });
}
</script>
<template>
  <div v-overlay="close" class="provider-modal-backdrop">
    <form class="provider-dialog model-dialog" role="dialog" aria-modal="true" aria-labelledby="model-dialog-title" @submit.prevent="submit">
      <header class="dialog-header"><h2 id="model-dialog-title">{{ model ? '编辑模型' : '添加模型' }}</h2><button class="dialog-close" type="button" aria-label="关闭" @click="close"><AppIcon name="close" :size="18" /></button></header>
      <div class="dialog-form model-form">
        <div class="form-grid">
          <label>模型 ID<input v-model="form.modelId" required maxlength="200" placeholder="上游模型 ID" /></label>
          <label>显示名称<input v-model="form.displayName" required maxlength="200" /></label>
          <label>模型类型<select v-model="type" @change="route=defaults()"><option v-for="(_,key) in typeProtocols" :key="key" :value="key">{{ key==='unknown' ? '待配置，请选择类型' : key.toUpperCase() }}</option></select></label>
          <label>超时（毫秒）<input v-model.number="route.requestTimeout" type="number" min="1000" :max="chat ? 180000 : 900000" :placeholder="image ? '图片默认 300000' : '沿用供应商'" /></label>
        </div>
        <fieldset><legend>支持的协议</legend>
          <label v-for="(path,key) in protocols" :key="key" class="capability-check"><input type="checkbox" :checked="route.supportedProtocols.includes(String(key))" @change="toggle(String(key))" />{{ path }}</label>
        </fieldset>
        <div v-if="route.supportedProtocols.length" class="form-grid">
          <label>默认协议<select v-model="route.defaultProtocol"><option v-for="key in route.supportedProtocols" :key="key" :value="key">{{ protocols[key] || key }}</option></select></label>
          <label>覆盖默认端点<input v-model="route.endpointOverride" placeholder="可选，仅相对路径" maxlength="160" /></label>
        </div>
        <code class="endpoint">{{ preview || '待配置或暂无可用端点' }}</code>
        <fieldset v-if="chat"><legend>对话能力</legend>
          <label v-for="key in ['TEXT_INPUT','TEXT_OUTPUT','IMAGE_INPUT','STREAMING','TOOL_CALLING','STRUCTURED_OUTPUT']" :key="key" class="capability-check"><input v-model="route.capabilities" type="checkbox" :value="key" :disabled="mandatory.has(key)" />{{ capabilityLabels[key] }}</label>
          <small>请按上游实际能力勾选。保存后可在模型列表测试工具调用。</small>
        </fieldset>
        <fieldset v-if="chat" class="reasoning-config"><legend>推理能力与参数</legend>
          <label class="capability-check"><input v-model="route.capabilities" type="checkbox" value="REASONING" />模型支持推理</label>
          <template v-if="reasoning">
            <label>上游推理参数<select v-model="route.reasoningParameter"><option :value="undefined">不发送可选推理参数</option><option value="CHAT_REASONING_EFFORT" :disabled="route.defaultProtocol !== 'OPENAI_CHAT_COMPLETIONS'">Chat Completions · reasoning_effort</option><option value="RESPONSES_REASONING_EFFORT" :disabled="route.defaultProtocol !== 'OPENAI_RESPONSES'">Responses · reasoning.effort</option><option value="DEEPSEEK_THINKING" :disabled="route.defaultProtocol !== 'OPENAI_CHAT_COMPLETIONS'">DeepSeek thinking + reasoning_effort</option></select></label>
            <div v-if="route.reasoningParameter" class="effort-options"><span>支持档位</span><label v-for="level in efforts" :key="level"><input v-model="route.reasoningEfforts" type="checkbox" :disabled="level==='medium' && route.reasoningParameter==='DEEPSEEK_THINKING'" :value="level" />{{ effortLabels[level] }}</label></div>
            <label>默认档位<select v-model="route.defaultEffort"><option :value="undefined">默认（不指定）</option><option v-for="level in route.reasoningEfforts" :key="level" :value="level">{{ effortLabels[level] }}</option></select></label>
            <label v-if="route.defaultProtocol==='OPENAI_RESPONSES'" class="capability-check"><input v-model="route.reasoningSummary" type="checkbox" />请求公开推理摘要</label>
          </template>
        </fieldset>
        <template v-if="image">
          <small>按上游实际支持情况勾选图片生成和编辑协议。若要在对话中调整张数、尺寸、质量或遮罩，请勾选对应能力。留空不发送默认参数。</small>
          <ImageParametersForm v-model="route.defaultParameters" advanced />
          <label class="checkbox-line"><input v-model="form.defaultImage" type="checkbox" :disabled="!form.enabled" />设为默认图片模型</label>
          <label v-if="route.supportedProtocols.includes('OPENAI_IMAGE_EDITS')">最多参考图数<input v-model.number="route.maxReferences" type="number" min="1" max="4" placeholder="1" /></label>
        </template>
        <label class="checkbox-line"><input v-model="form.enabled" type="checkbox" />启用模型</label>
        <label v-if="chat" class="checkbox-line"><input v-model="form.isDefault" type="checkbox" :disabled="!form.enabled" />设为默认聊天模型</label>
        <p v-if="requestError" class="field-error" role="alert">{{ requestError }}</p>
      </div>
      <footer class="dialog-actions"><button class="secondary-button" type="button" @click="close">取消</button><button class="primary-button" :disabled="store.busy || !form.modelId.trim() || !form.displayName.trim()">保存模型</button></footer>
    </form>
  </div>
</template>
<style scoped>.endpoint{overflow-wrap:anywhere;color:var(--text-brand);font-size:var(--font-size-xs)}.capability-note{color:var(--text-soft);font-size:var(--font-size-sm)}.model-dialog .capability-check{width:auto;overflow-wrap:anywhere}.model-dialog select{min-width:0;max-width:100%}.reasoning-config{display:grid;gap:12px}.effort-options{display:flex;flex-wrap:wrap;gap:12px}.effort-options label{display:flex;align-items:center;gap:5px}</style>
