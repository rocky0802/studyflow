<script setup lang="ts">
import { computed, ref } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import type { OcrItem } from '../types/ocr.types';
import { downloadText, tableCsv } from '../utils/export.utils';
const props = defineProps<{ item?: OcrItem; aiText?: string }>();
const emit = defineEmits<{ exported: [] }>();
const dialog = ref<HTMLDialogElement>(); const source = ref<'edited' | 'original' | 'ai' | 'structured'>('edited'); const format = ref<'txt' | 'md' | 'tex' | 'csv' | 'json'>('txt'); const error = ref('');
const formats = computed(() => [{ id: 'txt', label: 'TXT', description: '纯文本，通用易读', available: true }, { id: 'md', label: 'Markdown', description: '保留标题与段落', available: true }, { id: 'json', label: 'JSON', description: '原始与结构化数据', available: true }, { id: 'tex', label: 'LaTeX', description: '公式源码', available: Boolean(props.item?.result?.latex || props.item?.result?.formulas?.length) }, { id: 'csv', label: 'CSV', description: '表格，可用 Excel 打开', available: Boolean(props.item?.result?.tables?.length) }] as const);
function open() { error.value = ''; source.value = 'edited'; format.value = 'txt'; dialog.value?.showModal(); }
function download() {
  if (!props.item?.result) return; error.value = '';
  const result = props.item.result; const raw = props.item.originalResult || result;
  const structured = { structuredData: result.structuredData, formulas: result.formulas, tables: result.tables,
    questions: result.questions, blocks: result.blocks, confidence: result.confidence,
    imageWidth: result.imageWidth, imageHeight: result.imageHeight, splitRatio: props.item.task.splitRatio };
  let content = source.value === 'original' ? raw.originalText : source.value === 'ai' ? props.aiText || '' : source.value === 'structured' ? JSON.stringify(structured, null, 2) : props.item.text;
  if (source.value === 'structured' && format.value !== 'json') { error.value = '结构化数据请使用 JSON 格式导出。'; return; }
  if (format.value === 'json') content = JSON.stringify({ source: source.value, sample: Boolean(props.item.sample), taskId: props.item.task.id || undefined, fileName: props.item.task.fileName, content: source.value === 'structured' ? JSON.parse(content) : content, originalResult: source.value === 'original' ? raw : undefined }, null, 2);
  if (format.value === 'tex') { if (source.value === 'ai' || source.value === 'structured') { error.value = 'LaTeX 导出请选择原始结果或校对结果。'; return; } const r = source.value === 'original' ? raw : result; content = r.formulas?.map(f => f.displayMode ? `\\[\n${f.latex}\n\\]` : `\\(${f.latex}\\)`).join('\n\n') || r.latex || ''; }
  if (format.value === 'csv') { const r = source.value === 'original' ? raw : result; if (!r.tables?.length || source.value === 'ai' || source.value === 'structured') { error.value = 'CSV 需要后端返回的真实表格结构。'; return; } content = r.tables.map(tableCsv).join('\r\n\r\n'); }
  downloadText(props.item.task.fileName, content, format.value); emit('exported'); dialog.value?.close();
}
defineExpose({ open });
</script>
<template><dialog ref="dialog" v-dialog-overlay class="ocr-dialog" aria-label="导出识别结果"><header><h2>导出识别结果</h2><button class="ocr-icon-button" title="关闭导出弹窗" aria-label="关闭导出弹窗" @click="dialog?.close()"><AppIcon name="close" /></button></header><p class="ocr-muted">选择内容与格式，下载到本地设备。</p><label class="ocr-field">导出内容<select v-model="source"><option value="edited">用户校对结果</option><option value="original">原始 OCR 结果</option><option value="structured">结构化识别数据</option><option value="ai" :disabled="!aiText">AI 整理结果</option></select></label><div class="ocr-export-formats"><button v-for="option in formats" :key="option.id" :disabled="!option.available" :aria-pressed="format === option.id" @click="format = option.id"><strong>{{ option.label }}</strong><small>{{ option.description }}</small></button></div><p class="ocr-muted">CSV 已处理公式注入风险。Word、PDF、Excel 专用导出暂未接入。</p><p v-if="error" class="ocr-inline-error" role="alert">{{ error }}</p><div class="ocr-modal-actions"><button class="ocr-button" @click="dialog?.close()">取消</button><button class="ocr-button primary" @click="download"><AppIcon name="download" :size="16" />下载文件</button></div></dialog></template>
