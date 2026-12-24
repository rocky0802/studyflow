<script setup lang="ts">
import { computed, nextTick, ref } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import MarkdownRenderer from '@/shared/components/MarkdownRenderer.vue';

const content = defineModel<string>({ required: true });
const props = defineProps<{ readonly?: boolean }>();
const emit = defineEmits<{ assist: [text: string] }>();
const area = ref<HTMLTextAreaElement>();
const mode = ref<'edit' | 'split' | 'preview'>(props.readonly ? 'preview' : 'edit');
const range = ref({ start: 0, end: 0 });
const slash = ref(false);
const slashIndex = ref(0);
const history: string[] = [];
const future: string[] = [];
const tools = [
  { label: '一级标题', text: 'H1', before: '# ', sample: '标题' },
  { label: '二级标题', text: 'H2', before: '## ', sample: '标题' },
  { label: '三级标题', text: 'H3', before: '### ', sample: '标题' },
  { label: '加粗', text: 'B', before: '**', after: '**', sample: '粗体' },
  { label: '斜体', text: 'I', before: '*', after: '*', sample: '斜体' },
  { label: '删除线', text: 'S', before: '~~', after: '~~', sample: '删除线' },
  { label: '无序列表', text: '•', before: '- ', sample: '列表项' },
  { label: '有序列表', text: '1.', before: '1. ', sample: '列表项' },
  { label: '待办事项', text: '☐', before: '- [ ] ', sample: '待办事项' },
  { label: '引用', text: '❝', before: '> ', sample: '引用内容' },
  { label: '行内代码', text: '</>', before: '`', after: '`', sample: 'code' },
  { label: '代码块', text: '{ }', before: '```text\n', after: '\n```', sample: '代码' },
  { label: '表格', text: '▦', before: '', sample: '| 标题 | 说明 |\n| --- | --- |\n| 内容 | 内容 |' },
  { label: '链接', text: '↗', before: '[', after: '](https://example.com)', sample: '链接文字' },
  { label: '分割线', text: '—', before: '\n---\n', sample: '' }
];
const hasSelection = computed(() => range.value.start !== range.value.end);
function remember() {
  if (!area.value) return;
  range.value = { start: area.value.selectionStart, end: area.value.selectionEnd };
}
function set(value: string) { history.push(content.value); if (history.length > 100) history.shift(); future.length = 0; content.value = value; }
function editHistory(undo: boolean) {
  const from = undo ? history : future, to = undo ? future : history;
  const value = from.pop();
  if (value === undefined) return;
  to.push(content.value);
  content.value = value;
  void focus();
}
async function focus(start?: number, end = start) {
  if (mode.value === 'preview' && !props.readonly) mode.value = 'edit';
  await nextTick();
  area.value?.focus();
  if (start !== undefined) area.value?.setSelectionRange(start, end ?? start);
  remember();
}
function insert(text: string, target: 'cursor' | 'replace' | 'end' = 'cursor') {
  const start = target === 'end' ? content.value.length : target === 'replace' ? range.value.start : range.value.end;
  const end = target === 'replace' ? range.value.end : start;
  const prefix = target === 'end' && content.value ? '\n\n' : '';
  set(content.value.slice(0, start) + prefix + text + content.value.slice(end));
  void focus(start + prefix.length + text.length);
}
function format(tool: typeof tools[number], fromSlash = false) {
  const end = range.value.end;
  const start = fromSlash ? Math.max(0, end - 1) : range.value.start;
  const text = content.value.slice(start, end);
  const inner = (fromSlash ? '' : text) || tool.sample;
  const block = ['# ', '## ', '### ', '- ', '1. ', '- [ ] ', '> ', '```text\n'].includes(tool.before) || tool.label === '表格';
  const prefix = (block && start > 0 && content.value[start - 1] !== '\n' ? '\n' : '') + tool.before;
  const suffix = (tool.after || '') + (block && end < content.value.length && content.value[end] !== '\n' ? '\n' : '');
  set(content.value.slice(0, start) + prefix + inner + suffix + content.value.slice(end));
  slash.value = false;
  void focus(start + prefix.length, start + prefix.length + inner.length);
}
function update(event: Event) {
  const input = event.target as HTMLTextAreaElement;
  set(input.value);
  remember();
  if ((event as InputEvent).isComposing) { slash.value = false; return; }
  slash.value = /(?:^|\n)\/$/.test(input.value.slice(0, input.selectionStart));
  slashIndex.value = 0;
}
function keys(event: KeyboardEvent) {
  if (event.isComposing || event.keyCode === 229) return;
  if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 'z') { event.preventDefault(); editHistory(!event.shiftKey); return; }
  if (!slash.value) return;
  if (event.key === 'Escape') { event.preventDefault(); slash.value = false; }
  else if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
    event.preventDefault();
    slashIndex.value = (slashIndex.value + (event.key === 'ArrowDown' ? 1 : tools.length - 1)) % tools.length;
    void nextTick(() => area.value?.parentElement?.querySelector('[aria-selected="true"]')?.scrollIntoView({ block: 'nearest' }));
  } else if (event.key === 'Enter') {
    event.preventDefault();
    const tool = tools[slashIndex.value];
    if (tool) format(tool, true);
  }
}
function selection() { return content.value.slice(range.value.start, range.value.end); }
defineExpose({ insert, selection, focus });
</script>

<template>
  <div class="nt-editor">
    <div class="nt-format-bar">
      <div v-if="!readonly && mode !== 'preview'" class="nt-format-items" aria-label="Markdown 工具栏">
        <button class="nt-icon" type="button" title="撤销" aria-label="撤销" @mousedown.prevent @click="editHistory(true)">↶</button>
        <button class="nt-icon" type="button" title="重做" aria-label="重做" @mousedown.prevent @click="editHistory(false)">↷</button>
        <button v-for="tool in tools" :key="tool.label" class="nt-icon" type="button" :title="tool.label" :aria-label="tool.label" @mousedown.prevent @click="format(tool)">{{ tool.text }}</button>
      </div>
      <div v-if="!readonly" class="nt-segment" aria-label="编辑模式">
        <button v-for="option in (['edit','split','preview'] as const)" :key="option" type="button" :aria-pressed="mode === option" @click="mode = option">{{ { edit: '编辑', split: '分屏', preview: '预览' }[option] }}</button>
      </div>
    </div>
    <div class="nt-editor-body" :class="{ 'nt-split': mode === 'split' }">
      <div v-if="mode !== 'preview'" class="nt-source-editor">
        <div v-if="hasSelection && !slash" class="nt-selection-tools" aria-label="选中文本操作">
          <button v-for="tool in tools.filter(item => ['加粗', '斜体', '链接'].includes(item.label))" :key="tool.label" class="nt-icon" :title="tool.label" :aria-label="tool.label" @mousedown.prevent @click="format(tool)">{{ tool.text }}</button>
          <button class="nt-icon" title="对选中文本使用 AI" aria-label="对选中文本使用 AI" @mousedown.prevent @click="emit('assist', selection())"><AppIcon name="brain" :size="17" /></button>
        </div>
        <textarea ref="area" :value="content" aria-label="笔记正文" placeholder="开始记录，或输入 / 选择格式…" spellcheck="false" @input="update" @select="remember" @click="remember(); slash = false" @keyup="remember" @keydown="keys" @blur="slash = false"></textarea>
        <div v-if="slash" class="nt-slash" role="listbox" aria-label="快捷命令">
          <button v-for="(tool, index) in tools" :key="tool.label" type="button" role="option" :aria-selected="index === slashIndex" @mousedown.prevent @click="format(tool, true)">{{ tool.label }}</button>
        </div>
      </div>
      <div v-if="mode !== 'edit'" class="nt-preview"><MarkdownRenderer v-if="content.trim()" :content="content" /><p v-else class="nt-muted">笔记正文为空</p></div>
    </div>
  </div>
</template>
