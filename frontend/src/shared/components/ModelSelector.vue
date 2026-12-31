<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref, useId } from 'vue';
import AppIcon from './AppIcon.vue';
import ProviderLogo from './ProviderLogo.vue';
import { useProviderStore } from '@/modules/provider/stores/provider.store';
import { supports } from '@/modules/provider/utils/routing';
import type { ModelCapability, ModelType, Operation } from '@/modules/provider/types/provider.types';

const props = withDefaults(defineProps<{ modelId?: string; operation?: Operation | readonly Operation[]; types?: ModelType[]; placeholder?: string; disabled?: boolean }>(), { modelId: '', operation:'chat', types: () => [], placeholder: '选择模型' });
const emit = defineEmits<{ 'update:modelId': [value: string] }>();
const store = useProviderStore();
const open = ref(false);
const query = ref('');
const root = ref<HTMLElement>();
const trigger = ref<HTMLButtonElement>();
const search = ref<HTMLInputElement>();
const menuId = useId();
const capabilities: Record<ModelCapability, { label: string; icon: InstanceType<typeof AppIcon>['$props']['name'] }> = {
  text: { label: '文本对话', icon: 'message' }, vision: { label: '视觉理解', icon: 'eye' }, reasoning: { label: '深度推理', icon: 'brain' },
  'tool-calling': { label: '工具调用', icon: 'wrench' }, streaming: { label: '流式输出', icon: 'zap' }, audio: { label: '音频', icon: 'mic' },
  file: { label: '文件理解', icon: 'file' }, 'structured-output': { label: '结构化输出', icon: 'note' }, embedding: { label: '向量嵌入', icon: 'database' },
  rerank: { label: '重排序', icon: 'layers' }, asr: { label: '语音识别', icon: 'mic' }, ocr: { label: '文字识别', icon: 'scan' }, tts: { label: '语音合成', icon: 'mic' }
};
const availableModels = computed(() => store.available(props.operation));
const groups = computed(() => store.providers.map(provider => ({ provider, models: availableModels.value.filter(model => model.providerId === provider.id && `${provider.name} ${model.displayName} ${model.modelId}`.toLowerCase().includes(query.value.trim().toLowerCase())) })).filter(group => group.models.length));
const selected = computed(() => availableModels.value.find(model => model.id === props.modelId));
const selectedProvider = computed(() => store.providers.find(provider => provider.id === selected.value?.providerId));
function close(restoreFocus = false) { open.value = false; if (restoreFocus) trigger.value?.focus(); }
async function toggle() { open.value = !open.value; if (open.value) { query.value = ''; await nextTick(); search.value?.focus(); } }
function choose(id: string) { emit('update:modelId', id); close(true); }
function outside(event: PointerEvent) { if (!root.value?.contains(event.target as Node)) close(); }
function navigate(event: KeyboardEvent) {
  if (event.key === 'Escape') { event.preventDefault(); close(true); return; }
  if (!['ArrowDown', 'ArrowUp', 'Home', 'End'].includes(event.key)) return;
  if (event.target === search.value && !['ArrowDown', 'ArrowUp'].includes(event.key)) return;
  const options = Array.from(root.value?.querySelectorAll<HTMLButtonElement>('[role="option"]') || []);
  if (!options.length) return;
  event.preventDefault();
  const index = options.indexOf(document.activeElement as HTMLButtonElement);
  const next = event.key === 'Home' ? 0 : event.key === 'End' ? options.length - 1 : (index + (event.key === 'ArrowUp' ? -1 : 1) + options.length) % options.length;
  options[next]?.focus();
}
onMounted(() => document.addEventListener('pointerdown', outside));
onUnmounted(() => document.removeEventListener('pointerdown', outside));
</script>

<template>
  <div ref="root" class="model-selector-wrap" @keydown="navigate" @focusout="event => { if (!root?.contains(event.relatedTarget as Node)) close(); }">
    <button ref="trigger" class="model-selector" type="button" :disabled="disabled" :aria-expanded="open" aria-haspopup="dialog" :aria-controls="menuId" :aria-label="operation.includes('generate') || operation.includes('edit') ? '选择图片模型' : '选择聊天模型'" @click="toggle">
      <ProviderLogo :preset="selectedProvider?.presetId" /><span>{{ selected?.displayName || (store.error ? '模型加载失败' : availableModels.length ? placeholder : '配置模型') }}</span><AppIcon name="chevron" :size="15" :class="{ rotated: open }" />
    </button>
    <div v-if="open" :id="menuId" class="model-selector-menu" role="dialog" aria-label="模型选择">
      <div class="model-selector-search"><AppIcon name="search" :size="17" /><input ref="search" v-model="query" placeholder="搜索模型或供应商" aria-label="搜索模型或供应商" /></div>
      <div class="model-selector-list" role="listbox" aria-label="可用模型">
        <div v-for="group in groups" :key="group.provider.id" role="group" :aria-label="group.provider.name" class="model-provider-group">
          <div class="model-provider-heading"><ProviderLogo :preset="group.provider.presetId" /><span>{{ group.provider.name }}</span></div>
          <button v-for="model in group.models" :key="model.id" class="model-option" type="button" role="option" :aria-selected="model.id === modelId" @click="choose(model.id)">
            <span class="model-option-copy">
              <strong>{{ model.displayName }}</strong><small>{{ model.modelId }}</small>
              <span class="model-capabilities">
                <span v-for="capability in model.capabilities" :key="capability" :title="capabilities[capability]?.label || capability" :aria-label="capabilities[capability]?.label || capability" tabindex="0"><AppIcon :name="capabilities[capability]?.icon || 'info'" :size="15" /></span>
                <span v-if="operation.includes('generate') && supports(model, 'generate')" class="image-capability"><AppIcon name="image" :size="15" />生成图片</span>
                <span v-if="operation.includes('edit') && supports(model, 'edit')" class="image-capability"><AppIcon name="pencil" :size="15" />编辑图片</span>
              </span>
            </span>
            <AppIcon v-if="model.id === modelId" name="check" :size="17" />
          </button>
        </div>
        <p v-if="!groups.length">{{ availableModels.length ? '没有匹配的模型' : '没有适用于此操作的模型，请检查协议、能力和启用状态。' }}</p>
      </div>
      <RouterLink class="model-manage-link" to="/providers" @click="close()"><AppIcon name="settings" :size="16" />模型服务管理<AppIcon name="external" :size="14" /></RouterLink>
    </div>
  </div>
</template>

<style scoped>
.image-capability{align-items:center;gap:4px;font-size:var(--font-size-xs);color:var(--text-brand)}
.model-selector-wrap{position:relative;min-width:0;max-width:100%}.model-selector{display:flex;max-width:100%;height:auto;align-items:center;gap:8px;padding:0 10px;border:1px solid var(--line);border-radius:10px;color:var(--text);background:var(--surface);cursor:pointer;font-size:var(--font-size-base);font-weight:var(--font-weight-medium);min-height:36px;padding-top:6px;padding-bottom:6px;}.model-selector:hover{background:var(--surface-muted)}.model-selector>span:not(.provider-logo){overflow:hidden;text-overflow:ellipsis;white-space:nowrap}.model-selector>.app-icon{flex:none;color:var(--text-soft)}.rotated{transform:rotate(180deg)}.model-selector-menu{position:absolute;z-index:60;top:44px;right:0;width:min(340px,calc(100vw - 32px));padding:8px;border:1px solid var(--line);border-radius:14px;background:var(--surface);box-shadow:0 12px 40px #0f172a1a}.model-selector-search{display:flex;align-items:center;gap:8px;padding:10px;border:1px solid var(--line);border-radius:8px;color:var(--text-soft);background:var(--surface-muted)}.model-selector-search input{width:100%;min-width:0;border:0;outline:0;color:var(--text);background:transparent;font-size:var(--font-size-sm);}.model-selector-list{max-height:min(380px,calc(100dvh - 260px));overflow:auto;overscroll-behavior:contain}.model-provider-heading{display:flex;align-items:center;gap:6px;padding:12px 6px 5px;color:var(--text-soft);font-size:var(--font-size-xs);font-weight:var(--font-weight-medium);}.model-provider-heading .provider-logo{transform:scale(.75)}.model-option{display:flex;width:100%;align-items:center;justify-content:space-between;gap:12px;padding:10px 12px;border:0;border-radius:8px;color:var(--text);background:transparent;cursor:pointer;text-align:left}.model-option:hover{background:var(--surface-muted)}.model-option[aria-selected='true']{color:var(--text-brand);background:var(--accent-soft)}.model-option-copy{display:flex;min-width:0;flex-direction:column;gap:5px}.model-option strong{overflow:hidden;font-size:var(--font-size-base);font-weight:var(--font-weight-medium);text-overflow:ellipsis}.model-option small{overflow-wrap:anywhere;color:var(--text-soft);font-size:var(--font-size-xs);}.model-capabilities{display:flex;flex-wrap:wrap;gap:10px;margin-top:3px;color:var(--text-soft)}.model-capabilities>span{display:inline-flex}.model-selector-list p{padding:18px 10px;color:var(--text-soft);font-size:var(--font-size-base);line-height:1.6}.model-manage-link{display:flex;align-items:center;gap:8px;margin-top:8px;padding:12px 8px 6px;border-top:1px solid var(--line);color:var(--text-soft);font-size:var(--font-size-sm);text-decoration:none}.model-manage-link:hover{color:var(--text-brand)}.model-manage-link>.app-icon:last-child{margin-left:auto}:is(button,a,input,[tabindex]):focus-visible{outline:2px solid var(--accent);outline-offset:2px}
</style>
