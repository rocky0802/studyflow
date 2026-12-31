<script setup lang="ts">
import { computed, onMounted, onScopeDispose, ref } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import { ApiError } from '@/shared/api/client';
import { BUSINESS_TIME_LABEL, formatBusinessTime } from '@/shared/utils/businessTime';
import { ocrApi } from '@/modules/ocr/api/ocr.api';
import { isTerminal, ocrModes, statusLabels, type OcrEngine, type OcrMode, type OcrProfile, type OcrTask } from '@/modules/ocr/types/ocr.types';
import type { ModelConfig } from '../types/provider.types';

const props = defineProps<{ model: ModelConfig }>();
const emit = defineEmits<{ close: [] }>();
const engine = ref<OcrEngine>();
const task = ref<OcrTask>();
const profile = ref<OcrProfile>('VISION');
const mode = ref<OcrMode>('GENERAL');
const language = ref('auto');
const languageNames: Record<string,string> = { auto: '自动识别', zh: '简体中文', en: '英语', 'zh-en': '中英混合' };
const consent = ref(false);
const busy = ref(false);
const loaded = ref(false);
const error = ref('');
const pending = ref<{ key: string; profile: OcrProfile; mode: OcrMode; language: string; revision: string }>();
const running = computed(() => Boolean(task.value && !isTerminal(task.value.status)));
const locked = computed(() => busy.value || running.value || Boolean(pending.value));
const eligible = computed(() => Boolean(engine.value?.available && engine.value.revision));
const modes = computed(() => ocrModes.filter(item => item.id !== 'HANDWRITING' && engine.value?.supportedModes.includes(item.id)));
const phase = computed(() => {
  if (!task.value) return '';
  if (task.value.status === 'PROCESSING') return '正在联系供应商并识别测试图片';
  if (task.value.status === 'COMPLETED') return '测试通过';
  if (task.value.status === 'FAILED') return ['TIMEOUT', 'OCR_DEADLINE', 'OCR_EXECUTION_UNCERTAIN'].includes(task.value.errorCode ?? '') ? '测试超时或执行结果未知' : '测试失败';
  return statusLabels[task.value.status];
});
const lifecycle = new AbortController();
let timer: number | undefined;

async function perform(action: () => Promise<void>) {
  if (busy.value || lifecycle.signal.aborted) return;
  window.clearTimeout(timer);
  busy.value = true;
  error.value = '';
  try {
    await action();
    if (!lifecycle.signal.aborted && running.value) timer = window.setTimeout(() => refresh(), 1200);
  } catch (cause) {
    if (!lifecycle.signal.aborted) error.value = cause instanceof Error ? cause.message : '测试请求未完成。';
  } finally { busy.value = false; }
}

async function loadEngine() {
  consent.value = false;
  loaded.value = false;
  engine.value = (await ocrApi.engines(lifecycle.signal)).find(item => item.id === props.model.id);
  if (engine.value?.profile) profile.value = engine.value.profile;
  if (engine.value && !engine.value.supportedLanguages.includes(language.value)) language.value = engine.value.supportedLanguages[0] || 'auto';
  if (modes.value.length && !modes.value.some(item => item.id === mode.value)) mode.value = modes.value[0]!.id;
  loaded.value = true;
}

function refresh() {
  return perform(async () => {
    if (task.value) {
      task.value = await ocrApi.task(task.value.id, lifecycle.signal);
      if (!running.value) await loadEngine();
      return;
    }
    await loadEngine();
    task.value = engine.value?.latestTest;
  });
}

function submit() {
  const revision = engine.value?.revision;
  if (!pending.value && (!revision || !eligible.value || !loaded.value || !consent.value || running.value)) return;
  return perform(async () => {
    const request = pending.value ?? { key: crypto.randomUUID(), profile: profile.value, mode: mode.value, language: language.value, revision: revision! };
    pending.value = request;
    consent.value = false;
    try {
      task.value = await ocrApi.test(props.model.id, request.profile, request.mode, request.language, request.revision, request.key, lifecycle.signal);
      pending.value = undefined;
      if (!running.value) await loadEngine();
    } catch (cause) {
      if (cause instanceof ApiError && cause.status >= 400 && cause.status < 500 && cause.status !== 408) {
        pending.value = undefined;
        if (cause.status === 409) await loadEngine();
      }
      throw cause;
    }
  });
}

function cancel() {
  const id = task.value?.id;
  if (!running.value || !id) return;
  return perform(async () => {
    task.value = await ocrApi.cancel(id, lifecycle.signal);
    await loadEngine();
  });
}

function close() {
  if ((running.value || pending.value) && !window.confirm('关闭窗口不会取消供应商请求，测试可能继续。确定关闭？')) return;
  emit('close');
}
onMounted(refresh);
onScopeDispose(() => { lifecycle.abort(); window.clearTimeout(timer); });
</script>

<template>
  <div v-overlay="close" class="provider-modal-backdrop">
    <section class="provider-dialog ocr-test-dialog" role="dialog" aria-modal="true" aria-labelledby="ocr-test-title">
      <header class="dialog-header">
        <h2 id="ocr-test-title">OCR 专项测试 · {{ model.displayName }}</h2>
        <button type="button" class="dialog-close" aria-label="关闭" @click="close"><AppIcon name="close" :size="18" /></button>
      </header>
      <div class="dialog-form">
        <p>只发送服务端生成的已知内容测试图，不发送个人图片。测试仅验证当前模型配置下选定的模式和语言，不代表实际资料的识别准确率。</p>
        <label>识别策略
          <select v-model="profile" disabled>
            <option value="DEEPSEEK">DeepSeek-OCR 专用提示词</option>
            <option value="VISION">通用视觉提示词（结构化模式）</option>
          </select>
        </label>
        <label>识别模式
          <select v-model="mode" :disabled="locked">
            <option v-for="item in modes" :key="item.id" :value="item.id">{{ item.label }}</option>
          </select>
        </label>
        <label>识别语言
          <select v-model="language" :disabled="locked || !engine || engine.supportedLanguages.length < 2">
            <option v-for="code in engine?.supportedLanguages" :key="code" :value="code">{{ languageNames[code] || code }}</option>
          </select>
        </label>
        <small>使用工作台对应的 OCR 策略和 Chat Completions 协议。语言选项指定测试图片的文字，不向供应商发送语言参数。缺少可靠的手写测试图；工作台仍可主动尝试手写识别。</small>
        <label class="ocr-test-consent"><input v-model="consent" type="checkbox" :disabled="locked || !eligible" />
          我同意将测试图发送至 {{ engine?.providerName || '当前供应商' }}，测试及有限重试可能计费。
        </label>
        <small v-if="loaded && !engine">未找到该模型，请刷新模型服务。</small>
        <small v-if="engine?.unavailableReason">{{ engine.unavailableReason }}</small>
        <template v-if="task">
          <strong role="status">{{ phase }} · {{ ocrModes.find(item => item.id === task?.mode)?.label }} / {{ task.language }}</strong>
          <small>{{ task.profile }} · {{ BUSINESS_TIME_LABEL }} {{ formatBusinessTime(task.completedAt || task.createdAt) }} · 已重试 {{ task.retryCount ?? 0 }} 次</small>
          <small v-if="task.durationMs != null">任务耗时 {{ task.durationMs }} ms · Token（输入 / 输出 / 总计）：{{ task.usage?.prompt_tokens ?? '未提供' }} / {{ task.usage?.completion_tokens ?? '未提供' }} / {{ task.usage?.total_tokens ?? '未提供' }}</small>
          <p v-if="task.errorMessage" role="alert">{{ task.errorMessage }} <code v-if="task.errorCode">{{ task.errorCode }}</code></p>
        </template>
        <p v-if="busy && !task" role="status">正在请求 StudyFlow 后端…</p>
        <p v-if="error" role="alert">{{ error }}</p>
        <small v-if="pending">提交结果未知。恢复时使用同一提交标识，不会新建另一条测试任务。</small>
      </div>
      <footer class="dialog-actions">
        <button v-if="error && !pending" type="button" class="secondary-button" :disabled="busy" @click="refresh">刷新状态</button>
        <button v-if="pending" type="button" class="primary-button" :disabled="busy" @click="submit">恢复提交</button>
        <button v-else-if="running" type="button" class="secondary-button" :disabled="busy" @click="cancel">取消测试</button>
        <button v-else type="button" class="primary-button" :disabled="locked || !consent || !eligible || !loaded" @click="submit">开始 OCR 测试</button>
      </footer>
    </section>
  </div>
</template>

<style scoped>
.ocr-test-dialog { max-height: 90dvh; overflow: auto; }
.dialog-form { font-size: var(--font-size-helper); overflow-wrap: anywhere; }
.ocr-test-consent { display: flex; align-items: baseline; gap: .5rem; }
.dialog-form small { color: var(--text-muted); }
</style>
