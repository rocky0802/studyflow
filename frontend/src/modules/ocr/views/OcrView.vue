<script setup lang="ts">
import { computed, onBeforeUnmount, ref } from 'vue';
import { onBeforeRouteLeave, useRouter } from 'vue-router';
import AppIcon from '@/shared/components/AppIcon.vue';
import { stageLearningTask } from '@/modules/learning/handoff';
import OcrImageEditor from '../components/OcrImageEditor.vue';
import OcrResultPanel from '../components/OcrResultPanel.vue';
import OcrAiAssistant from '../components/OcrAiAssistant.vue';
import OcrHistoryList from '../components/OcrHistoryList.vue';
import OcrExportDialog from '../components/OcrExportDialog.vue';
import OcrIntegrationDialog from '../components/OcrIntegrationDialog.vue';
import { useOcrWorkspace } from '../composables/useOcrWorkspace';
import { imageLimits } from '../utils/image.utils';
import { downloadText, formatBytes } from '../utils/export.utils';
import { ocrApi } from '../api/ocr.api';
import { ocrEngineLabels, ocrModes, statusLabels } from '../types/ocr.types';
import type { OcrAdvancedOption, OcrItem, OcrTask } from '../types/ocr.types';
import { createOcrSample, ocrDemoEnabled } from '../mocks/ocr.sample';
import '../styles/ocr.css';

const workspace = useOcrWorkspace();
const router = useRouter();
function taskDraft() {
  captureSelection();
  const text = (selectedText.value || current.value?.text || '').trim();
  if (!text || current.value?.sample) return;
  if (text.length > 1000 && !window.confirm('任务描述最多保留前 1000 个字符。继续生成草稿？也可以先选中一段文字。')) return;
  stageLearningTask(text);
  void router.push({ path: '/learning', query: { action: 'new' } });
}
const { items, currentId, current, capabilities, capabilityLoading, serviceError, notice, error, uploading, running, settings, engine, engineLanguages, verification, canRecognize, history, historyQuery, historyTotal, historyLoading, historyError } = workspace;
const imageEditor = ref<InstanceType<typeof OcrImageEditor>>();
const canStartItem = (item: OcrItem) => !imageEditor.value?.cropMode && workspace.canStartItem(item);
const canRetryItem = (item: OcrItem) => !imageEditor.value?.cropMode && workspace.canRetryItem(item);
function changeRange(event: Event) {
  mobileTab.value = 'image';
  imageEditor.value?.chooseRange((event.target as HTMLSelectElement).value === 'CROP');
}
const historyDialog = ref<HTMLDialogElement>(); const resultPanel = ref<InstanceType<typeof OcrResultPanel>>(); const exportDialog = ref<InstanceType<typeof OcrExportDialog>>(); const integration = ref<InstanceType<typeof OcrIntegrationDialog>>();
const mobileTab = ref<'image' | 'result'>('image'); const highlighted = ref(''); const selectedText = ref(''); const aiText = ref(''); const saving = ref(false); const advanced = ref(false); const batchSelected = ref<string[]>([]);
const currentBusy = computed(() => Boolean(current.value && workspace.itemBusy(current.value)));
const allTasks = computed(() => items.value.filter(item => !item.sample));
const engines = computed(() => capabilities.value?.engines || []);
const { activeProbe, testing } = workspace;
const modeLabels = computed(() => Object.fromEntries(ocrModes.map(mode => {
  const selected = engine.value;
  if (!selected?.available) return [mode.id, '未验证'];
  if (!selected.supportedModes.includes(mode.id)) return [mode.id, '不支持'];
  const state = mode.id === settings.mode ? verification.value : selected.verification?.[mode.id]?.[settings.language];
  return [mode.id, ocrEngineLabels[state ?? 'UNVERIFIED']];
})));
const engineMessage = computed(() => {
  const selected = engine.value;
  if (!selected) return '请选择可用引擎。';
  if (!selected.available) return selected.unavailableReason;
  if (!selected.supportedModes.includes(settings.mode)) return '当前引擎不支持此模式，请手动选择其他引擎。';
  const prefix = selected.type === 'LOCAL' ? '本地引擎自检通过，图片和结果保存在 StudyFlow 服务器，不发送给第三方。' : '';
  if (settings.mode === 'HANDWRITING') return prefix + '缺少可靠的手写检测样本，暂不自动验证。可主动识别，请核对数字。';
  const latest = selected.latestTest;
  const reason = latest?.mode === settings.mode && latest.language === settings.language ? latest.errorMessage : '';
  switch (verification.value) {
    case 'TESTING': return prefix + '正在识别服务器生成的测试图。';
    case 'VERIFIED': return prefix + '此模式和语言已通过专项验证。';
    case 'UNSUPPORTED': return reason || '该模型不支持图片输入，请更换引擎。';
    case 'TEST_FAILED': return prefix + `检测失败：${reason || '请重新检测以查看原因。'}`;
    default: return prefix + '此模式和语言尚未验证，点击重新检测可测试实际识别能力。';
  }
});
const canSubmitCurrent = computed(() => Boolean(current.value && (canStartItem(current.value) || canRetryItem(current.value))));
const completed = computed(() => items.value.filter(item => item.result && !item.sample));
const selectedResults = computed(() => completed.value.filter(item => batchSelected.value.includes(item.localId)));
const advancedOptions: { id: OcrAdvancedOption; label: string }[] = [{ id: 'orientation', label: '自动方向检测' }, { id: 'paragraphs', label: '保留原始段落' }, { id: 'tables', label: '保留表格结构' }, { id: 'formulas', label: '保留数学公式' }, { id: 'layout', label: '自动版面分析' }];
function captureSelection() { selectedText.value = resultPanel.value?.selection() || ''; }
async function copy(value: string) { try { await navigator.clipboard.writeText(value); notice.value = '已复制到剪贴板。'; } catch { error.value = '浏览器未授予剪贴板权限，请选中文字后手动复制。'; } }
function applyAi(value: string, append: boolean) { if (!current.value) return; if (!append && !window.confirm('使用 AI 结果替换当前校对内容？原始 OCR 结果仍会保留。')) return; resultPanel.value?.apply(append ? `${current.value.text}\n\n${value}` : value); aiText.value = value; notice.value = '已更新校对内容，请核对后保存或导出。'; }
function openIntegration(kind: 'note' | 'knowledge' | 'chat', text = '') { captureSelection(); void integration.value?.open(kind, text); }
async function save() { if (saving.value) return; saving.value = true; try { await workspace.saveResult(); } finally { saving.value = false; } }
function remove(item = current.value) { if (!item) return; const warning = workspace.discardWarning([item]); if (warning && !window.confirm(`${warning}确定移除？`)) return; workspace.removeLocal(item); }
function sample() { const item = createOcrSample(); items.value.push(item); currentId.value = item.localId; mobileTab.value = 'result'; }
function toggleBatch(id: string, checked: boolean) { batchSelected.value = checked ? [...batchSelected.value, id] : batchSelected.value.filter(value => value !== id); }
function merge() { if (!selectedResults.value.length) return; const content = selectedResults.value.map((item, index) => `## ${index + 1}. ${item.task.fileName}\n\n${item.text}`).join('\n\n---\n\n'); downloadText('OCR-合并识别结果', content, 'md'); notice.value = '已按队列顺序合并并导出，包含每张图片的来源名称。'; }
function batchExport() { const results = selectedResults.value.map(item => ({ taskId: item.task.id, fileName: item.task.fileName, text: item.text, result: item.result })); if (results.length) downloadText('OCR-批量结果', JSON.stringify(results, null, 2), 'json'); }
async function downloadHistory(task: OcrTask) { try { const result = await ocrApi.result(task.id); downloadText(task.fileName, result.editedText ?? result.originalText, 'txt'); } catch (cause) { error.value = cause instanceof Error ? cause.message : '获取历史结果失败，请重试。'; } }
onBeforeRouteLeave(() => { const warning = workspace.discardWarning(); return !warning || window.confirm(`${warning}确定离开？`); });
onBeforeUnmount(() => { historyDialog.value?.close(); aiText.value = ''; selectedText.value = ''; });
</script>

<template>
  <section class="ocr-workspace" aria-label="OCR 智能识别工作台">
    <header class="ocr-page-header"><div class="ocr-page-title"><span class="ocr-page-mark"><AppIcon name="scan" :size="25" /></span><div><h1>OCR 智能识别</h1><p>提取图中文字，让每一份学习资料都能再次生长。</p></div></div><div class="ocr-header-actions"><span class="ocr-header-meta"><span></span>学习工具</span><button class="ocr-button" @click="historyDialog?.showModal()"><AppIcon name="clock" :size="17" />识别历史</button></div></header>
    <div class="ocr-mode-tabs" role="tablist" aria-label="识别类型"><button v-for="mode in ocrModes" :key="mode.id" role="tab" :aria-selected="settings.mode === mode.id" :disabled="running || testing" :title="`${mode.description} · ${modeLabels[mode.id]}`" @click="workspace.chooseMode(mode.id)"><span class="ocr-mode-icon"><AppIcon :name="mode.icon" :size="20" /></span><span><strong>{{ mode.label }}</strong><small>{{ mode.description }}</small></span><em>{{ modeLabels[mode.id] }}</em></button></div>
    <div class="ocr-parameter-bar">
      <label><AppIcon name="globe" :size="16" /><span>识别语言</span>
        <select v-model="settings.language" :disabled="running || testing || engineLanguages.length <= 1">
          <option v-if="engineLanguages.includes('auto')" value="auto">自动识别</option>
          <option v-for="language in capabilities?.languages.filter(l => l.id !== 'auto' && engineLanguages.includes(l.id))" :key="language.id" :value="language.id">{{ language.name }}<template v-if="engine?.type !== 'LOCAL'"> · {{ ocrEngineLabels[engine?.verification?.[settings.mode]?.[language.id] ?? 'UNVERIFIED'] }}</template></option>
        </select>
      </label>
      <span class="ocr-divider"></span>
      <label><AppIcon name="layers" :size="16" /><span>识别引擎</span>
        <select v-model="settings.engineId" :disabled="running || testing || !engines.length" @change="workspace.chooseEngine">
          <option v-if="!engine" :value="settings.engineId" disabled>{{ settings.engineId ? '原引擎已移除，请重新选择' : '请选择识别引擎' }}</option>
          <option v-for="option in engines" :key="option.id" :value="option.id" :disabled="!option.available || !option.supportedModes.includes(settings.mode)">
            {{ option.name }} / {{ option.providerName }} · {{ !option.available ? ocrEngineLabels[option.status] : !option.supportedModes.includes(settings.mode) ? '不支持' : ocrEngineLabels[option.verification[settings.mode]?.[option.supportedLanguages.includes(settings.language) ? settings.language : option.supportedLanguages[0] || 'auto'] ?? 'UNVERIFIED'] }}{{ option.unavailableReason ? `：${option.unavailableReason}` : '' }}
          </option>
        </select>
      </label>
      <span class="ocr-divider"></span>
      <label><AppIcon name="crop" :size="16" /><span>识别范围</span>
        <select :value="imageEditor?.cropMode || current?.edit.crop ? 'CROP' : 'IMAGE'" :disabled="!current?.file || currentBusy || running || uploading" @change="changeRange">
          <option value="IMAGE">整张图片</option><option value="CROP">手动裁剪区域</option>
        </select>
      </label>
      <button v-if="engine?.options?.length" class="ocr-text-button ocr-advanced-toggle" :aria-expanded="advanced" @click="advanced = !advanced"><AppIcon name="settings" :size="16" />高级选项<AppIcon name="chevron" :size="13" /></button>
    </div>
    <div v-if="advanced && engine?.options?.length" class="ocr-advanced-options"><label v-for="option in advancedOptions.filter(o => engine?.options?.includes(o.id))" :key="option.id"><input v-model="settings.options" type="checkbox" :value="option.id" :disabled="running" />{{ option.label }}</label></div>
    <div v-if="serviceError || capabilityLoading" class="ocr-service-notice" role="status"><AppIcon name="info" :size="17" /><span>{{ capabilityLoading ? '正在获取 OCR 引擎与服务能力…' : serviceError }}</span><button v-if="!capabilityLoading" class="ocr-text-button" @click="workspace.loadCapabilities">重新检测</button><RouterLink to="/providers">模型服务<AppIcon name="external" :size="13" /></RouterLink></div>
    <div v-else-if="engines.length" class="ocr-service-notice" role="status"><AppIcon name="eye" :size="17" /><span>{{ engineMessage }}<template v-if="canRecognize && engine?.thirdParty"> 授权后才会将图片发送至 {{ engine?.providerName }}。</template></span>
      <button class="ocr-text-button ocr-probe" :disabled="running || testing" @click="workspace.testEngine">{{ testing ? '检测中' : activeProbe || !engine?.available || settings.mode === 'HANDWRITING' || !engine.supportedModes.includes(settings.mode) ? '刷新状态' : '重新检测' }}</button>
      <RouterLink v-if="!canRecognize" to="/providers">模型服务</RouterLink>
    </div>
    <p v-if="error" class="ocr-alert error" role="alert"><AppIcon name="info" :size="17" /><span>{{ error }}</span><button class="ocr-icon-button" title="关闭错误提示" aria-label="关闭错误提示" @click="error = ''"><AppIcon name="close" :size="16" /></button></p><p v-if="notice" class="ocr-alert" role="status"><AppIcon name="check" :size="17" /><span>{{ notice }}</span><button class="ocr-icon-button" title="关闭提示" aria-label="关闭提示" @click="notice = ''"><AppIcon name="close" :size="16" /></button></p>
    <div class="ocr-mobile-tabs" role="tablist" aria-label="工作区域"><button role="tab" :aria-selected="mobileTab === 'image'" @click="mobileTab = 'image'">原始图片</button><button role="tab" :aria-selected="mobileTab === 'result'" @click="mobileTab = 'result'">识别结果<span v-if="current?.result"> · 已就绪</span></button></div>
    <div class="ocr-workbench" :class="`mobile-${mobileTab}`">
      <OcrImageEditor ref="imageEditor" :item="current" :allow-split="engine?.type === 'LOCAL' && canRecognize" :busy="currentBusy || running" :loading="uploading" :max-size="Math.min(imageLimits.maxFileSize, capabilities?.maxFileSize || imageLimits.maxFileSize)" :highlighted="highlighted" @files="workspace.addFiles" @edit="workspace.setEdit" @remove="remove" @highlight="highlighted = $event" />
      <OcrResultPanel ref="resultPanel" :item="current" :highlighted="highlighted" :saving="saving" :can-save="Boolean(capabilities?.resultEditing && !current?.sample)" @text="workspace.editText" @copy="copy" @export="exportDialog?.open()" @save="save" @highlight="highlighted = $event" @structured="() => { if (current) { current.dirty = true; current.structuredDirty = true; } }" />
    </div>
    <div class="ocr-workbench-actions"><div class="ocr-recognize-actions"><button v-if="currentBusy" class="ocr-button" :disabled="!capabilities?.cancellation && current?.task.status !== 'UPLOADING'" @click="current && workspace.cancel(current)"><AppIcon name="stop" :size="16" />取消识别</button><button v-else class="ocr-button primary ocr-start" :disabled="!canSubmitCurrent || running || uploading || saving" @click="workspace.start()"><AppIcon name="scan" :size="18" />{{ current?.task.status === 'FAILED' ? '重试识别' : current?.result ? '重新识别' : '开始识别' }}</button><span v-if="canRecognize" class="ocr-muted">{{ engine?.name }} · {{ current?.edit.crop ? '裁剪区域' : '整张图片' }}</span><button v-if="ocrDemoEnabled && !current?.sample" class="ocr-text-button" @click="sample">体验示例结果</button></div><div class="ocr-result-actions"><button class="ocr-button" :disabled="!current?.text" @click="openIntegration('note')"><AppIcon name="note" :size="16" />保存为笔记</button><button class="ocr-button" :disabled="!current?.text" @click="openIntegration('knowledge')"><AppIcon name="database" :size="16" />加入知识库</button><button class="ocr-button" :disabled="!current?.text" @click="openIntegration('chat')"><AppIcon name="message" :size="16" />发送至 AI</button></div></div>
    <button v-if="current?.text && !current.sample" class="ocr-button ocr-task-draft" @click="taskDraft"><AppIcon name="plus" :size="16" />生成学习任务草稿</button>
    <div @pointerdown.capture="captureSelection"><OcrAiAssistant :key="currentId" :content="current?.text || ''" :selected-text="selectedText" :sample="Boolean(current?.sample)" @apply="applyAi" @copy="copy" @note="text => openIntegration('note', text)" /></div>
    <section v-if="allTasks.length" class="ocr-queue"><header class="ocr-section-heading"><div><AppIcon name="list" :size="20" /><h2>识别任务</h2><span class="ocr-count">{{ allTasks.length }}</span><span class="ocr-muted">按添加顺序处理</span></div><div class="ocr-heading-actions"><button v-if="running" class="ocr-text-button" @click="workspace.stopBatch">停止后续提交</button><button v-else class="ocr-text-button" :disabled="saving || !allTasks.some(canRetryItem)" @click="workspace.start(true, true)">重试失败任务</button><button class="ocr-button primary" :disabled="running || uploading || !allTasks.some(i => i.task.status === 'LOCAL' && canStartItem(i))" @click="workspace.start(true)"><AppIcon name="play" :size="15" />批量识别</button></div></header><div class="ocr-queue-list"><article v-for="item in allTasks" :key="item.localId" class="ocr-queue-item" :class="{ active: currentId === item.localId }"><input type="checkbox" :checked="batchSelected.includes(item.localId)" :disabled="!item.result || item.sample" :aria-label="`选择合并 ${item.task.fileName}`" @change="toggleBatch(item.localId, ($event.target as HTMLInputElement).checked)" /><button class="ocr-queue-select" @click="currentId = item.localId; highlighted = ''; selectedText = ''; aiText = ''; mobileTab = 'image'"><img v-if="item.previewUrl" :src="item.previewUrl" alt="" /><span v-else class="ocr-queue-thumbnail"><AppIcon name="file" :size="22" /></span><span><strong>{{ item.task.fileName }}</strong><small>{{ formatBytes(item.task.fileSize) }} · {{ ocrModes.find(m => m.id === item.task.mode)?.label }}<span v-if="item.task.errorMessage"> · {{ item.task.errorMessage }}</span></small></span></button><div class="ocr-queue-status"><span class="ocr-pill" :class="{ success: item.task.status === 'COMPLETED', failure: item.task.status === 'FAILED' }">{{ statusLabels[item.task.status] }}</span><progress v-if="item.task.progress != null" :value="item.task.progress" max="100" :aria-label="`${item.task.fileName} 识别进度`"></progress><div v-else-if="workspace.itemBusy(item)" class="ocr-indeterminate" role="progressbar" aria-label="识别进行中"><span></span></div></div><button v-if="workspace.itemBusy(item)" class="ocr-icon-button" title="取消任务" aria-label="取消任务" :disabled="!capabilities?.cancellation && item.task.status !== 'UPLOADING'" @click="workspace.cancel(item)"><AppIcon name="stop" :size="16" /></button><button v-else class="ocr-icon-button" title="从本地队列移除，不删除服务器历史" aria-label="从本地队列移除" @click="remove(item)"><AppIcon name="close" :size="17" /></button></article></div><footer v-if="completed.length > 1" class="ocr-queue-footer"><span>{{ selectedResults.length }} 项已选择 · 合并顺序与队列一致</span><button class="ocr-text-button" :disabled="!selectedResults.length" @click="merge">合并为 Markdown</button><button class="ocr-text-button" :disabled="!selectedResults.length" @click="batchExport">批量导出 JSON</button></footer></section>
    <OcrHistoryList :tasks="history" :total="historyTotal" :loading="historyLoading" :error="historyError" :available="Boolean(capabilities?.history)" :query="historyQuery" @search="query => { Object.assign(historyQuery, query); workspace.loadHistory(); }" @open="workspace.openHistory" @download="downloadHistory" @remove="workspace.deleteHistory" />
    <footer class="ocr-page-footer"><span><AppIcon name="lock" :size="13" />图片不会自动发送至模型服务</span><span>识别后请校对重要信息，特别是公式与数字。</span></footer>
    <dialog ref="historyDialog" v-dialog-overlay class="ocr-dialog ocr-history-dialog" aria-label="全部识别历史"><header><h2>识别历史</h2><button class="ocr-icon-button" title="关闭历史记录" aria-label="关闭历史记录" @click="historyDialog?.close()"><AppIcon name="close" /></button></header><OcrHistoryList expanded :tasks="history" :total="historyTotal" :loading="historyLoading" :error="historyError" :available="Boolean(capabilities?.history)" :query="historyQuery" @search="query => { Object.assign(historyQuery, query); workspace.loadHistory(); }" @open="task => { workspace.openHistory(task); historyDialog?.close(); }" @download="downloadHistory" @remove="workspace.deleteHistory" /></dialog>
    <OcrExportDialog ref="exportDialog" :item="current" :ai-text="aiText" @exported="notice = '已生成本地导出文件。'" /><OcrIntegrationDialog ref="integration" :item="current" :capabilities="capabilities" :selected-text="selectedText" @notice="notice = $event" />
  </section>
</template>
