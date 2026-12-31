<script setup lang="ts">
import { formatBusinessTime } from '../../../shared/utils/businessTime';
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import { ocrApi } from '../api/ocr.api';
import { ocrModes, statusLabels } from '../types/ocr.types';
import type { OcrHistoryQuery, OcrTask } from '../types/ocr.types';
const props = defineProps<{ tasks: OcrTask[]; total: number; loading: boolean; error: string; available: boolean; query: OcrHistoryQuery; expanded?: boolean }>();
const emit = defineEmits<{ search: [query: OcrHistoryQuery]; open: [task: OcrTask]; download: [task: OcrTask]; remove: [tasks: OcrTask[], source: boolean] }>();
const filter = reactive({ ...props.query }); const selected = ref<string[]>([]); const deleteItems = ref<OcrTask[]>([]); const deleteSource = ref(false); const dialog = ref<HTMLDialogElement>();
const engines = ref<{ id: string; name: string }[]>([]);
const engineError = ref('');
watch(() => props.query, query => Object.assign(filter, query), { deep: true });
watch(() => [props.available, props.total, props.loading], async ([available, , loading], _, cleanup) => {
  if (!available || loading) return;
  const abort = new AbortController();
  cleanup(() => abort.abort());
  try {
    const value = await ocrApi.historyEngines(abort.signal);
    if (!abort.signal.aborted) { engines.value = value; engineError.value = ''; }
  }
  catch (cause) { if (!abort.signal.aborted) engineError.value = cause instanceof Error ? cause.message : '加载历史引擎失败。'; }
}, { immediate: true });
const selectedTasks = computed(() => props.tasks.filter(task => selected.value.includes(task.id)));
watch(() => props.tasks, () => { selected.value = []; });
function search(page = 1) { filter.page = page; emit('search', { ...filter }); }
function requestDelete(tasks: OcrTask[]) { deleteItems.value = tasks; deleteSource.value = false; dialog.value?.showModal(); }
function remove() { emit('remove', deleteItems.value, deleteSource.value); dialog.value?.close(); }
onBeforeUnmount(() => dialog.value?.close());
function dateLabel(date: string) { return formatBusinessTime(date, 'short'); }
</script>
<template>
  <section class="ocr-history"><header class="ocr-section-heading"><div><AppIcon name="clock" :size="20" /><h2>{{ expanded ? '识别历史记录' : '最近识别' }}</h2><span v-if="available" class="ocr-count">{{ total }}</span></div><button v-if="available" class="ocr-text-button" :disabled="loading" @click="search(filter.page)"><AppIcon name="refresh" :size="14" />刷新记录</button></header>
    <form v-if="available" class="ocr-history-filters" @submit.prevent="search()"><label class="ocr-search"><AppIcon name="search" :size="16" /><input v-model="filter.keyword" placeholder="搜索文件名称或识别内容" aria-label="搜索识别历史" /></label><select v-model="filter.mode" aria-label="按识别类型筛选" @change="search()"><option value="">全部类型</option><option v-for="mode in ocrModes" :key="mode.id" :value="mode.id">{{ mode.label }}</option></select><select v-model="filter.engineId" aria-label="按识别引擎筛选" @change="search()"><option value="">全部引擎</option><option v-if="filter.engineId && !engines.some(engine => engine.id === filter.engineId)" :value="filter.engineId">已选引擎</option><option v-for="engine in engines" :key="engine.id" :value="engine.id">{{ engine.name }}</option></select><select v-model="filter.status" aria-label="按任务状态筛选" @change="search()"><option value="">全部状态</option><option v-for="status in (['COMPLETED', 'FAILED', 'CANCELED', 'PROCESSING'] as const)" :key="status" :value="status">{{ statusLabels[status] }}</option></select><input v-model="filter.date" type="date" aria-label="按识别日期筛选" @change="search()" /><button class="ocr-button" type="submit">查询</button><button v-if="selectedTasks.length" type="button" class="ocr-button danger" @click="requestDelete(selectedTasks)">删除所选 ({{ selectedTasks.length }})</button></form>
    <p v-if="engineError && available" class="ocr-inline-error" role="alert">{{ engineError }}</p>
    <p v-if="error" class="ocr-inline-error" role="alert">{{ error }}</p><p v-if="loading" class="ocr-history-empty" role="status">正在加载识别记录…</p><div v-else-if="tasks.length" class="ocr-history-table-wrap"><table class="ocr-history-table"><thead><tr><th><input type="checkbox" aria-label="选择本页全部记录" :checked="selected.length === tasks.length" @change="selected = ($event.target as HTMLInputElement).checked ? tasks.map(t => t.id) : []" /></th><th>文件名称</th><th>识别类型</th><th>引擎 / 语言</th><th>识别时间</th><th>状态</th><th>操作</th></tr></thead><tbody><tr v-for="task in tasks" :key="task.id"><td><input v-model="selected" type="checkbox" :value="task.id" :aria-label="`选择 ${task.fileName}`" /></td><td><button class="ocr-history-file" @click="emit('open', task)"><AppIcon name="image" :size="19" /><span><strong>{{ task.fileName }}</strong><small v-if="task.durationMs != null">{{ (task.durationMs / 1000).toFixed(1) }} 秒</small></span></button></td><td>{{ ocrModes.find(mode => mode.id === task.mode)?.label }}</td><td>{{ task.engineName || task.engineId }}<small>{{ task.language }}</small></td><td>{{ dateLabel(task.createdAt) }}</td><td><span class="ocr-pill" :class="{ success: task.status === 'COMPLETED', failure: task.status === 'FAILED' }">{{ statusLabels[task.status] }}</span></td><td><div class="ocr-heading-actions"><button class="ocr-icon-button" title="打开记录并继续编辑" aria-label="打开记录并继续编辑" @click="emit('open', task)"><AppIcon name="pencil" :size="16" /></button><button class="ocr-icon-button" title="下载识别结果" aria-label="下载识别结果" :disabled="task.status !== 'COMPLETED'" @click="emit('download', task)"><AppIcon name="download" :size="16" /></button><button class="ocr-icon-button" title="删除识别记录" aria-label="删除识别记录" @click="requestDelete([task])"><AppIcon name="trash" :size="16" /></button></div></td></tr></tbody></table></div><div v-else class="ocr-history-empty"><AppIcon name="clock" :size="25" /><div><strong>{{ available ? '还没有识别记录' : '你的识别记录，会在这里有序保存' }}</strong><p>{{ available ? '完成第一次识别，或调整筛选条件查看其他记录。' : '历史记录将在 OCR 服务接入后启用，本地预览不会生成服务器记录。' }}</p></div></div>
    <footer v-if="total > 10" class="ocr-pagination"><button :disabled="query.page <= 1 || loading" @click="search(query.page - 1)">上一页</button><span>第 {{ query.page }} / {{ Math.ceil(total / 10) }} 页</span><button :disabled="query.page * 10 >= total || loading" @click="search(query.page + 1)">下一页</button></footer>
    <dialog ref="dialog" v-dialog-overlay class="ocr-dialog" aria-label="删除识别记录" @close="deleteItems = []"><header><h2>删除 {{ deleteItems.length }} 条识别记录</h2><button class="ocr-icon-button" title="关闭" aria-label="关闭" @click="dialog?.close()"><AppIcon name="close" /></button></header><p>将删除服务器上的任务及识别结果，此操作无法撤销。</p><label class="ocr-checkbox"><input v-model="deleteSource" type="checkbox" />同时删除原始图片（实际保留策略由服务器执行）</label><div class="ocr-modal-actions"><button class="ocr-button" @click="dialog?.close()">取消</button><button class="ocr-button danger" @click="remove">确认删除</button></div></dialog>
  </section>
</template>
