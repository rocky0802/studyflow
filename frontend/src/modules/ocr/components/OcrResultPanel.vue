<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import MarkdownRenderer from '@/shared/components/MarkdownRenderer.vue';
import OcrFormulaPreview from './OcrFormulaPreview.vue';
import { isTerminal, statusLabels } from '../types/ocr.types';
import type { OcrItem, OcrTable } from '../types/ocr.types';
import { tableMarkdown } from '../utils/export.utils';
const props = defineProps<{ item?: OcrItem; highlighted: string; saving: boolean; canSave: boolean }>();
const emit = defineEmits<{ text: [value: string]; copy: [value: string]; export: []; save: []; highlight: [id: string]; structured: [] }>();
const mode = ref<'text' | 'markdown' | 'structured' | 'raw'>('text'); const preview = ref(false); const findOpen = ref(false); const find = ref(''); const replace = ref(''); const textarea = ref<HTMLTextAreaElement>();
const undoStack = ref<string[]>([]); const redoStack = ref<string[]>([]); const blocksOpen = ref(false);
const text = computed(() => props.item?.text || ''); const result = computed(() => props.item?.result);
const characters = computed(() => Array.from(text.value.replace(/\s/g, '')).length);
const recognizing = computed(() => Boolean(props.item && props.item.task.status !== 'LOCAL' && !isTerminal(props.item.task.status)));
const matching = computed(() => find.value ? text.value.split(find.value).length - 1 : 0);
const structuredAvailable = computed(() => Boolean(result.value?.formulas?.length || result.value?.latex || result.value?.tables?.length || result.value?.questions?.length || result.value?.structuredData));
const raw = computed(() => result.value?.originalOutput ?? (props.item?.originalResult ? JSON.stringify(props.item.originalResult, null, 2) : '未返回原始模型输出。'));
watch(() => props.item?.localId, () => { undoStack.value = []; redoStack.value = []; findOpen.value = false; mode.value = 'text'; preview.value = false; });
function update(value: string) { if (value === text.value) return; undoStack.value.push(text.value); if (undoStack.value.length > 100) undoStack.value.shift(); redoStack.value = []; emit('text', value); }
function undo() { const value = undoStack.value.pop(); if (value !== undefined) { redoStack.value.push(text.value); emit('text', value); } }
function redo() { const value = redoStack.value.pop(); if (value !== undefined) { undoStack.value.push(text.value); emit('text', value); } }
function restore() { if (result.value && window.confirm('恢复原始 OCR 文本会替换当前校对文本，是否继续？')) update(result.value.originalText); }
function editStructured() {
  const r = result.value; if (!r) return;
  const value = [r.formulas?.map(f => f.displayMode ? `$$\n${f.latex}\n$$` : `$${f.latex}$`).join('\n\n') || r.latex, r.tables?.map(tableMarkdown).join('\n\n'), r.questions?.map(q => [q.number ? `${q.number}. ${q.stem}` : q.stem, q.options?.map(o => `${o.label}. ${o.text}`).join('\n'), q.answer ? `原文答案：${q.answer}` : '', q.explanation ? `原文解析：${q.explanation}` : ''].filter(Boolean).join('\n')).join('\n\n')].filter(Boolean).join('\n\n');
  update(value); emit('structured');
}
function merged(table: OcrTable) { return table.rows.some(row => row.some(cell => (cell.colSpan || 1) > 1 || (cell.rowSpan || 1) > 1)); }
function addRow(table: OcrTable) { const columns = Math.max(1, ...table.rows.map(row => row.length)); table.rows.push(Array.from({ length: columns }, () => ({ text: '' }))); editStructured(); }
function addColumn(table: OcrTable) { table.rows.forEach(row => row.push({ text: '' })); editStructured(); }
function removeColumn(table: OcrTable) { table.rows.forEach(row => row.pop()); editStructured(); }
function selectBlock(id: string) {
  emit('highlight', id); mode.value = 'text'; const block = result.value?.blocks?.find(value => value.id === id); if (!block) return;
  nextTick(() => { const index = text.value.indexOf(block.text); if (index >= 0) { textarea.value?.focus(); textarea.value?.setSelectionRange(index, index + block.text.length); } });
}
watch(() => props.highlighted, value => {
  if (!value) return;
  const block = result.value?.blocks?.find(item => item.id === value); blocksOpen.value = true;
  nextTick(() => {
    document.getElementById(`ocr-block-${value}`)?.scrollIntoView({ block: 'nearest' });
    if (block && textarea.value) { const index = text.value.indexOf(block.text); if (index >= 0) { textarea.value.setSelectionRange(index, index + block.text.length); const line = text.value.slice(0, index).split('\n').length - 1; textarea.value.scrollTop = line * 27; } }
  });
});
function keyboard(event: KeyboardEvent) { if (!(event.ctrlKey || event.metaKey)) return; if (event.key.toLowerCase() === 'z') { event.preventDefault(); event.shiftKey ? redo() : undo(); } if (event.key.toLowerCase() === 'y') { event.preventDefault(); redo(); } if (event.key.toLowerCase() === 'f') { event.preventDefault(); findOpen.value = !findOpen.value; } }
defineExpose({ selection: () => textarea.value && textarea.value.selectionEnd > textarea.value.selectionStart ? text.value.slice(textarea.value.selectionStart, textarea.value.selectionEnd) : '', apply: update });
</script>
<template>
  <section class="ocr-panel ocr-result" @keydown="keyboard">
    <header class="ocr-panel-heading"><div><span class="ocr-step">02</span><h2>识别结果</h2><span v-if="item" class="ocr-pill" :class="{ success: item.task.status === 'COMPLETED' && !item.sample }">{{ item.sample ? '示例内容' : statusLabels[item.task.status] }}</span></div><div class="ocr-heading-actions"><button class="ocr-icon-button" title="复制全部内容" aria-label="复制全部内容" :disabled="!text" @click="emit('copy', text)"><AppIcon name="copy" :size="17" /></button><button class="ocr-icon-button" title="导出结果" aria-label="导出结果" :disabled="!result" @click="emit('export')"><AppIcon name="download" :size="17" /></button><details class="ocr-more"><summary title="更多编辑操作" aria-label="更多编辑操作"><AppIcon name="ellipsis" :size="18" /></summary><div><button :disabled="!result" @click="findOpen = !findOpen">查找与替换</button><button :disabled="!result" @click="textarea?.focus(); textarea?.select()">全选文本</button><button :disabled="!result" @click="restore">恢复原始文本</button><button :disabled="!canSave || !item?.dirty || saving" @click="emit('save')">{{ saving ? '正在保存…' : '保存校对结果' }}</button></div></details></div></header>
    <div class="ocr-result-tabs" role="tablist" aria-label="识别结果格式"><button v-for="tab in ([{ id: 'text', label: '纯文本' }, { id: 'markdown', label: 'Markdown' }, { id: 'structured', label: '结构化' }, { id: 'raw', label: '原始结果' }] as const)" :key="tab.id" role="tab" :aria-selected="mode === tab.id" :disabled="tab.id === 'structured' && !structuredAvailable" @click="mode = tab.id">{{ tab.label }}</button><span v-if="item?.sample">示例</span><span v-else-if="item?.dirty" class="ocr-unsaved">未保存</span></div>
    <div v-if="findOpen && result" class="ocr-find"><input v-model="find" aria-label="查找文本" placeholder="查找文本" /><input v-model="replace" aria-label="替换为" placeholder="替换为" /><button :disabled="!matching" @click="update(text.split(find).join(replace))">替换全部 {{ matching ? `(${matching})` : '' }}</button><button title="关闭查找" aria-label="关闭查找" @click="findOpen = false"><AppIcon name="close" :size="15" /></button></div>
    <div class="ocr-result-body" :inert="recognizing" :aria-busy="recognizing">
      <template v-if="result">
        <div v-if="item?.sample" class="ocr-result-notice"><AppIcon name="info" :size="15" />示例内容，不是对已上传图片的识别结果。</div><div v-else-if="item?.stale" class="ocr-result-notice">图片或参数已更改，重新识别后才会得到对应结果。</div>
        <template v-if="mode === 'text' || mode === 'markdown'">
          <div class="ocr-edit-toolbar"><button title="撤销" aria-label="撤销" :disabled="!undoStack.length" @click="undo"><AppIcon name="undo" :size="16" /></button><button title="重做" aria-label="重做" :disabled="!redoStack.length" @click="redo"><AppIcon name="redo" :size="16" /></button><span class="ocr-divider"></span><button class="ocr-text-button" @click="findOpen = !findOpen"><AppIcon name="search" :size="15" />查找替换</button><button v-if="mode === 'markdown'" class="ocr-text-button ocr-toolbar-last" @click="preview = !preview">{{ preview ? '编辑源码' : '渲染预览' }}</button><small v-else class="ocr-toolbar-last">点击文字，直接校对</small></div>
          <MarkdownRenderer v-if="mode === 'markdown' && preview" :content="text" class="ocr-markdown-preview" /><textarea v-else ref="textarea" class="ocr-result-textarea" :value="text" aria-label="编辑识别结果" spellcheck="false" placeholder="没有识别到文字，可在此补充内容。" @input="update(($event.target as HTMLTextAreaElement).value)"></textarea>
          <details v-if="result.blocks?.length" :open="blocksOpen" class="ocr-block-list">
            <summary @click.prevent="blocksOpen = !blocksOpen">识别分块与置信度（{{ result.blocks.length }}）<template v-if="result.blocks.some(b => b.needsReview)"> · 有待核对内容</template></summary>
            <button v-for="block in result.blocks" :id="`ocr-block-${block.id}`" :key="block.id" :class="{ highlighted: highlighted === block.id, 'low-confidence': block.needsReview || (block.confidence != null && block.confidence < .8) }" @mouseenter="emit('highlight', block.id)" @click="selectBlock(block.id)">
              <span>{{ block.text }}</span><small v-if="block.needsReview">待核对</small><small v-else-if="block.confidence != null">{{ Math.round(block.confidence * 100) }}%</small>
            </button>
          </details>
        </template>
        <div v-else-if="mode === 'structured'" class="ocr-structured">
          <article v-for="formula in result.formulas" :key="formula.id" class="ocr-formula"><header><strong>LaTeX 公式</strong><button class="ocr-text-button" @click="emit('copy', formula.latex)">复制公式</button></header><textarea v-model="formula.latex" aria-label="编辑 LaTeX 公式" rows="3" @input="editStructured"></textarea><label><input v-model="formula.displayMode" type="checkbox" @change="editStructured" />独立公式</label><OcrFormulaPreview :latex="formula.latex" :display-mode="formula.displayMode" /></article>
          <article v-if="result.latex && !result.formulas?.length" class="ocr-formula"><label>LaTeX 源码<textarea v-model="result.latex" rows="3" @input="editStructured"></textarea></label><OcrFormulaPreview :latex="result.latex" /><button class="ocr-text-button" @click="emit('copy', result.latex)">复制公式</button></article>
          <article v-for="table in result.tables" :key="table.id" class="ocr-structured-table"><header><strong>{{ table.title || '识别表格' }}</strong><button class="ocr-text-button" @click="emit('copy', tableMarkdown(table))">复制表格</button></header><div class="ocr-table-scroll"><table><tbody><tr v-for="(row, rowIndex) in table.rows" :key="rowIndex"><component :is="rowIndex < table.headerRows ? 'th' : 'td'" v-for="(cell, columnIndex) in row" :key="columnIndex" :rowspan="cell.rowSpan || 1" :colspan="cell.colSpan || 1" :class="{ 'low-confidence': cell.confidence != null && cell.confidence < .8 }"><input v-model="cell.text" :aria-label="`第 ${rowIndex + 1} 行第 ${columnIndex + 1} 列`" @input="editStructured" /></component></tr></tbody></table></div><div class="ocr-table-actions"><button :disabled="merged(table)" @click="addRow(table)">添加行</button><button :disabled="merged(table)" @click="addColumn(table)">添加列</button><button :disabled="merged(table) || table.rows.length <= 1" @click="table.rows.pop(); editStructured()">删除末行</button><button :disabled="merged(table) || (table.rows[0]?.length || 0) <= 1" @click="removeColumn(table)">删除末列</button></div><small v-if="merged(table)">合并单元格结构已保留，为避免破坏结构，仅支持编辑内容。</small></article>
          <article v-for="question in result.questions" :key="question.id" class="ocr-question"><header><strong>{{ question.number ? `第 ${question.number} 题` : '识别试题' }}</strong><span>{{ question.type }}</span><button class="ocr-text-button" @click="emit('copy', [question.stem, ...(question.options?.map(o => `${o.label}. ${o.text}`) || [])].join('\n'))">复制题目</button></header><textarea v-model="question.stem" aria-label="编辑题干" rows="4" @input="editStructured"></textarea><label v-for="option in question.options" :key="option.label">{{ option.label }}<input v-model="option.text" aria-label="编辑选项" @input="editStructured" /></label><label v-if="question.answer != null">原文已有答案<input v-model="question.answer" @input="editStructured" /></label><label v-if="question.explanation != null">原文已有解析<textarea v-model="question.explanation" @input="editStructured"></textarea></label><small>此处仅展示 OCR 提取的原文。AI 生成的解析请在下方智能整理中查看。</small></article>
          <pre v-if="result.structuredData">{{ JSON.stringify(result.structuredData, null, 2) }}</pre>
        </div><pre v-else class="ocr-raw">{{ raw }}</pre>
      </template>
      <div v-else class="ocr-empty"><span class="ocr-result-empty-icon"><AppIcon :name="recognizing ? 'scan' : 'file'" :size="34" /></span><h3>{{ item && item.task.status !== 'LOCAL' ? statusLabels[item.task.status] : '文字将在这里呈现' }}</h3><p>{{ item?.task.errorMessage || '上传图片并开始识别，即可在这里校对、编辑与整理内容。' }}</p><div v-if="recognizing" class="ocr-indeterminate" role="progressbar" aria-label="识别任务进行中"><span></span></div><span v-else class="ocr-empty-features">可编辑文本 <i>·</i> Markdown <i>·</i> 结构化结果</span></div>
    </div>
    <footer class="ocr-result-footer"><span>{{ characters }} 字<span v-if="item?.task.engineName"> · {{ item.task.engineName }}</span><span v-if="item?.task.durationMs != null"> · {{ (item.task.durationMs / 1000).toFixed(1) }} s</span><span v-if="item?.task.usage"> · Token（输入 / 输出 / 总计）：{{ item.task.usage.prompt_tokens ?? '未提供' }} / {{ item.task.usage.completion_tokens ?? '未提供' }} / {{ item.task.usage.total_tokens ?? '未提供' }}</span></span><span v-if="result?.confidence != null">置信度 {{ Math.round(result.confidence * 100) }}%</span><span v-else>{{ item?.dirty ? '编辑仅保留在本次页面，请导出或保存' : result ? '原始结果已独立保留' : '识别完成后支持编辑' }}</span></footer>
  </section>
</template>
