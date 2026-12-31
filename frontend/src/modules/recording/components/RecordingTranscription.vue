<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue';
import { onBeforeRouteLeave, onBeforeRouteUpdate } from 'vue-router';
import MarkdownRenderer from '@/shared/components/MarkdownRenderer.vue';
import { useProviderStore } from '@/modules/provider/stores/provider.store';
import { knowledgeApi } from '@/modules/knowledge/api/knowledge.api';
import { useRecordingStore } from '../stores/recording.store';
import { recordingApi } from '../api/recording.api';
import type { RecordingRecord } from '../types/recording.types';

const props = defineProps<{ record: RecordingRecord }>();
const store = useRecordingStore(), providers = useProviderStore();
const id = props.record.id;
const models = computed(() => providers.available('asr'));
const texts = computed(() => providers.available('chat'));
const model = ref(''), chat = ref(''), language = ref(props.record.language === '中文' ? 'zh' : props.record.language || 'auto');
const progress = ref(''), error = ref(''), message = ref('');
const fields = { transcription: 'transcriptText', summary: 'summaryText', points: 'pointsText', outline: 'outlineText' } as const;
type Tab = keyof typeof fields;
const tabs: Record<Tab, string> = { transcription: '课堂转写', summary: '课堂总结', points: '知识点', outline: '学习提纲' };
const tab = ref<Tab>('transcription');
const editing = ref(false), draft = ref(''), baseId = ref('');
const content = computed(() => props.record[fields[tab.value]] || '');
const bases = ref<Awaited<ReturnType<typeof knowledgeApi.list>>>([]);
const busy = computed(() => !!progress.value || !!props.record.taskType);
const dirty = computed(() => editing.value && draft.value !== content.value);
function mayLeave() {
  if (progress.value === '保存内容') return false;
  return !dirty.value || confirm('当前编辑尚未保存，确定放弃修改？');
}
onBeforeRouteLeave(mayLeave);
onBeforeRouteUpdate((to, from) => to.params.recordingId === from.params.recordingId || mayLeave());
function selectTab(next: Tab) {
  if (tab.value === next || !mayLeave()) return;
  tab.value = next;
  editing.value = false;
}
function toggleEdit() {
  if (editing.value) { if (mayLeave()) editing.value = false; }
  else { draft.value = content.value; editing.value = true; }
}
function discardForDelete() {
  if (!mayLeave()) return false;
  editing.value = false;
  return true;
}
defineExpose({ discardForDelete });
function warnUnload(event: BeforeUnloadEvent) { event.preventDefault(); event.returnValue = ''; }
watch(dirty, (changed, _, cleanup) => {
  if (!changed) return;
  window.addEventListener('beforeunload', warnUnload);
  cleanup(() => window.removeEventListener('beforeunload', warnUnload));
}, { flush: 'sync' });
onMounted(async () => {
  try {
    await providers.initialize();
    model.value = providers.defaults.asr || '';
    chat.value = providers.defaults.chat || '';
  } catch { error.value = '无法加载模型，请检查连接后重试。'; }
});
async function run(label: string, action: () => Promise<unknown>, success = '') {
  if (busy.value) return;
  progress.value = label; error.value = message.value = '';
  try { await action(); message.value = success; }
  catch (e) { error.value = e instanceof Error ? e.message : '操作失败，请重试'; }
  finally { progress.value = ''; }
}
function transcribe() {
  const chosen = models.value.find(m => m.id === model.value);
  if (!chosen || !confirm(`确认已获授权，将音频交给 ${chosen.displayName} 转写？可能产生费用。成功后会替换原转写及 AI 结果。`)) return;
  void run('提交转写', () => store.change(id, () => recordingApi.transcribe(id,{modelId:chosen.id,language:language.value})));
}
function generate(type:'summary'|'points'|'outline') {
  const chosen = texts.value.find(m => m.id === chat.value);
  if (!chosen || !confirm(`将转写交给 ${chosen.displayName} 生成${tabs[type]}，可能产生费用。已有的同类结果将被替换。`)) return;
  void run('提交任务', () => store.change(id, () => recordingApi.summarize(id,type,chosen.id)));
}
function save() {
  if (tab.value === 'transcription' && props.record.hasAiResults && !confirm('修改转写会清除旧总结、知识点和提纲，不会覆盖已保存的笔记。继续？')) return;
  const changes = { [fields[tab.value]]: draft.value };
  void run('保存内容', async () => {
    await store.change(id, () => recordingApi.update(id, changes));
    editing.value = false;
  }, '已保存');
}
function copy() {
  void run('复制内容', () => navigator.clipboard.writeText(content.value), '已复制 Markdown 原文');
}
async function listBases() {
  bases.value = await knowledgeApi.list();
  if (!bases.value.length) throw new Error('请先创建知识库。');
}
</script>
<template>
  <section class="transcription" aria-label="课堂转写与 AI 整理">
    <div class="ai-tabs" role="group" aria-label="课堂内容">
      <button v-for="(label, key) in tabs" :key="key" type="button" :class="{ active: tab === key }"
        :aria-pressed="tab === key" @click="selectTab(key)">{{ label }}</button>
    </div>
    <p v-if="!store.cloud[id]" class="reading-empty">录音目前仅保存在本机。同步到 StudyFlow 服务器后可手动提交语音转写，取得转写后再用文本模型整理。同步本身不会调用模型。 <RouterLink to="/providers">配置模型</RouterLink></p>
    <button v-else-if="record.detailPending" class="button button-secondary" :disabled="busy" @click="run('加载详情', () => store.refresh(id))">课堂内容尚未加载，点击重试</button>
    <template v-else>
      <template v-if="tab === 'transcription'">
        <div v-if="models.length" class="tools">
          <select v-model="model" aria-label="转写模型"><option value="">选择转写模型</option><option v-for="m in models" :key="m.id" :value="m.id">{{ m.displayName }}</option></select>
          <select v-model="language" aria-label="转写语言"><option value="auto">自动识别</option><option value="zh">中文</option><option value="en">英文</option><option value="yue">粤语</option><option value="ja">日语</option><option value="ko">韩语</option></select>
          <button class="button button-primary" :disabled="busy || editing || !models.some(m => m.id === model)" @click="transcribe">{{ content ? '重新转写' : '开始转写' }}</button>
        </div>
        <RouterLink v-else to="/providers">配置语音转写模型</RouterLink>
        <small v-if="record.asrModel">上次转写：{{ record.asrModel }} · {{ record.transcriptLanguage || language }}</small>
      </template>
      <template v-else-if="record.transcriptText">
        <div v-if="texts.length" class="tools">
          <select v-model="chat" aria-label="整理模型"><option value="">选择文本模型</option><option v-for="m in texts" :key="m.id" :value="m.id">{{ m.displayName }}</option></select>
          <button class="button button-primary" :disabled="busy || editing || !texts.some(m => m.id === chat)" @click="generate(tab)">{{ content ? '重新生成' : `生成${tabs[tab]}` }}</button>
        </div>
        <RouterLink v-else to="/providers">配置文本模型</RouterLink>
        <small v-if="record.textModel">上次整理：{{ record.textModel }}</small>
      </template>
      <div v-if="tab === 'transcription' || record.transcriptText || content" class="tools">
        <button class="button button-secondary" type="button" :disabled="busy" @click="toggleEdit">{{ editing ? '取消编辑' : '编辑' }}</button>
        <button v-if="editing" class="button button-primary" type="button" :disabled="busy || !dirty || !draft.trim()" @click="save">保存{{ tabs[tab] }}</button>
        <button v-else-if="content" class="button button-secondary" type="button" :disabled="busy" @click="copy">复制</button>
      </div>
      <textarea v-if="editing" v-model="draft" :disabled="busy" :aria-label="tab === 'transcription' ? '转写文本' : tabs[tab]" placeholder="支持 Markdown" rows="12" maxlength="900000" />
      <MarkdownRenderer v-else-if="content" class="recording-reading" :content="content" :math="true" />
      <p v-else class="reading-empty">{{ tab === 'transcription' ? '暂无转写。可选择语音转写模型，或点击编辑手动录入。' : record.transcriptText ? `尚未生成${tabs[tab]}。` : '请先完成课堂转写，再使用 AI 课堂助手。' }}</p>
      <template v-if="record.transcriptText">
        <div class="tools">
          <RouterLink v-if="record.noteId" :to="`/notes/${record.noteId}`">查看已保存的笔记</RouterLink>
          <button v-else class="button button-secondary" :disabled="busy || dirty" @click="run('保存笔记', async () => { await recordingApi.note(id); await store.refresh(id); }, '已保存到学习笔记')">保存为学习笔记</button>
          <button v-if="!bases.length" class="button button-secondary" :disabled="busy || dirty" @click="run('加载知识库',listBases)">选择知识库</button>
          <template v-else>
            <select v-model="baseId" aria-label="目标知识库"><option value="">选择知识库</option><option v-for="base in bases" :key="base.id" :value="base.id">{{ base.name }}</option></select>
            <button class="button button-secondary" :disabled="busy || dirty || !baseId" @click="run('提交转写', () => recordingApi.knowledge(id,baseId), '已提交文档，请在知识库查看索引进度')">导入转写</button>
          </template>
        </div>
      </template>
      <small v-if="record.elapsedMs != null">上次处理耗时 {{ (record.elapsedMs / 1000).toFixed(1) }} 秒</small>
    </template>
    <p v-if="busy" role="status">{{ record.taskType ? tabs[record.taskType] : progress }}…</p>
    <p v-if="message" role="status">{{ message }}</p>
    <p v-if="error || record.lastError" role="alert">{{ error || record.lastError }}</p>
  </section>
</template>
<style scoped>
.transcription{min-width:0;display:grid;grid-template-columns:minmax(0,1fr);gap:12px;overflow-wrap:anywhere}
.transcription>a,.transcription>button{justify-self:start}
.recording-reading,.reading-empty{min-width:0;padding:clamp(12px,2vw,24px);border:1px solid var(--line);border-radius:8px}
.reading-empty{background:var(--surface-muted);color:var(--text-soft)}
.tools{display:flex;flex-wrap:wrap;gap:8px;max-width:100%}
select,textarea{max-width:100%;min-width:0;color:inherit;background:var(--surface);border:1px solid var(--line);border-radius:9px;padding:9px;font:inherit}
textarea{resize:vertical;box-sizing:border-box;width:100%;line-height:1.7}
p{margin:0}small{color:var(--text-soft)}[role=alert]{color:var(--danger,#dc5353)}
</style>
