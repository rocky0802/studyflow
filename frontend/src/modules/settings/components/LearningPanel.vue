<script setup lang="ts">
import { formatBusinessTime, timeZoneLabel } from '@/shared/utils/businessTime';
import { computed, onMounted, onUnmounted, ref, watch } from 'vue';
import { onBeforeRouteLeave, onBeforeRouteUpdate } from 'vue-router';
import { storageKeys } from '@/shared/constants/storageKeys';
import { ApiError } from '@/shared/api/client';
import * as api from '../api/settings.api';
import type { LearningSettings } from '../types/settings.types';
import SettingsItem from './SettingsItem.vue';
import SettingsSection from './SettingsSection.vue';

const emit = defineEmits<{ notice: [message: string] }>();
const form = ref<LearningSettings>(), saved = ref(''), memory = ref<api.MemorySummary>();
const error = ref(''), memoryError = ref(''), busy = ref(''), dialog = ref<'edit'|'clear'|'reset'>();
const draft = ref(''), editVersion = ref(0);
const conflict = ref(false);
const dirty = computed(() => form.value && JSON.stringify(form.value) !== saved.value);
const valid = computed(() => {
  const n = form.value?.dailyGoalMinutes;
  return n != null && n >= 5 && n <= 600 && n % 5 === 0 && !!form.value?.reviewTime;
});
const statuses = { EMPTY: '暂无记忆', READY: '已更新', GENERATING: '生成中', FAILED: '更新失败，已保留原摘要', UNAVAILABLE: '模型不可用，请检查默认文本模型' };
const generating = computed(() => busy.value === 'refresh' || memory.value?.status === 'GENERATING');
const token = localStorage.getItem(storageKeys.accessToken);
let disposed = false, timer: number, saveTimer: number;
function active() {
  if (!disposed && token && token === localStorage.getItem(storageKeys.accessToken)) return true;
  form.value = memory.value = dialog.value = undefined;
  draft.value = '';
  error.value = '登录状态已变更，请刷新页面';
  return false;
}
function accept(value: LearningSettings) {
  form.value = value;
  saved.value = JSON.stringify(value);
  conflict.value = false;
}
function message(e: unknown) { return e instanceof Error ? e.message : '操作失败，请重试'; }
async function readMemory() {
  if (!active()) return;
  try {
    const value = await api.getMemorySummary();
    if (active() && (!memory.value || value.version >= memory.value.version)) memory.value = value;
  } catch (e) { memoryError.value = message(e); }
  window.clearTimeout(timer);
  if (active() && memory.value?.status === 'GENERATING') timer = window.setTimeout(readMemory, 4000);
}
async function load() {
  if (!active() || busy.value) return;
  window.clearTimeout(saveTimer);
  if (dirty.value && !window.confirm('放弃未保存的学习偏好并重新读取？')) {
    queueSave();
    return;
  }
  busy.value = 'load'; error.value = memoryError.value = '';
  await Promise.all([api.getLearningSettings().then(value => { if (active()) accept(value); })
    .catch(e => { error.value = message(e); }), readMemory()]);
  busy.value = '';
}
async function save(reset = false, automatic = false) {
  if (!active() || !form.value || busy.value || conflict.value || (!reset && !valid.value)) return;
  window.clearTimeout(saveTimer);
  busy.value = 'save'; error.value = '';
  try {
    const value = reset ? await api.resetLearningSettings(form.value.revision) : await api.saveLearningSettings(form.value);
    if (!active()) return;
    accept(value); dialog.value = undefined;
    if (!automatic) emit('notice', reset ? '已恢复默认学习偏好' : '学习偏好已保存');
    if (reset) { memory.value = undefined; await readMemory(); }
  } catch (e) {
    conflict.value = e instanceof ApiError && e.status === 409;
    error.value = conflict.value ? '学习偏好已在其他位置更新。当前修改尚未保存，重新读取前可以先记录这些修改。' : message(e);
    dialog.value = undefined;
  }
  finally { busy.value = ''; }
}
function queueSave() {
  window.clearTimeout(saveTimer);
  if (dirty.value && valid.value && !busy.value && !dialog.value && !error.value && !conflict.value) {
    saveTimer = window.setTimeout(() => void save(false, true), 700);
  }
}
watch([() => JSON.stringify(form.value), busy, dialog], queueSave);
function canLeave() {
  if (busy.value === 'save') return false;
  return !dirty.value || window.confirm('学习偏好尚未保存，确定离开？');
}
function beforeUnload(event: BeforeUnloadEvent) {
  if (!dirty.value) return;
  event.preventDefault();
  event.returnValue = '';
}
onBeforeRouteLeave(canLeave);
onBeforeRouteUpdate((to, from) => to.query.section === from.query.section || canLeave());
function open(action: 'edit'|'clear') {
  if (!active() || !memory.value) return;
  draft.value = memory.value.summary; editVersion.value = memory.value.version;
  memoryError.value = ''; dialog.value = action;
}
function closeDialog() {
  if (!busy.value && (dialog.value !== 'edit' || draft.value === memory.value?.summary || confirm('确定放弃未保存的摘要？'))) dialog.value = undefined;
}
async function change(action: 'toggle'|'edit'|'refresh'|'clear') {
  if (!active() || !memory.value || busy.value) return;
  busy.value = action; memoryError.value = '';
  const { enabled, version } = memory.value;
  try {
    const value = await (action === 'edit' ? api.saveMemorySummary(draft.value, editVersion.value)
      : action === 'refresh' ? api.refreshMemorySummary(version)
      : action === 'toggle' ? api.setMemoryEnabled(!enabled, version) : api.clearMemory(editVersion.value));
    if (!active()) return;
    memory.value = value; dialog.value = undefined; draft.value = '';
    if (action === 'toggle' && form.value && value.revision === form.value.revision + 1) {
      const patch = { memoryConsent: value.enabled, revision: value.revision };
      saved.value = JSON.stringify({ ...JSON.parse(saved.value), ...patch });
      Object.assign(form.value, patch);
    }
    emit('notice', action === 'toggle' ? (value.enabled ? '已开启记忆' : '已关闭记忆') : action === 'clear' ? '长期记忆已清空' : '记忆摘要已更新');
  } catch (e) {
    memoryError.value = message(e);
    if (action === 'refresh' || (e instanceof ApiError && e.status === 409)) await readMemory();
  } finally { busy.value = ''; }
}
onMounted(() => {
  window.addEventListener('storage', active);
  window.addEventListener('beforeunload', beforeUnload);
  void load();
});
onUnmounted(() => {
  disposed = true;
  window.removeEventListener('storage', active);
  window.removeEventListener('beforeunload', beforeUnload);
  window.clearTimeout(timer);
  window.clearTimeout(saveTimer);
});
</script>

<template>
  <p v-if="error" role="alert">{{ error }}</p>
  <fieldset v-if="form" class="learning-fields" :disabled="!!busy">
    <SettingsSection title="学习目标与教学" description="保存后，同一账号在其他设备上也能读取这些偏好。">
      <SettingsItem title="每日学习目标" description="5 至 600 分钟，每次调整 5 分钟。">
        <div class="range-setting"><input v-model.number="form.dailyGoalMinutes" type="range" min="5" max="600" step="5" aria-label="每日学习目标" />
          <input v-model.number="form.dailyGoalMinutes" type="number" min="5" max="600" step="5" required aria-label="目标分钟数" /> 分钟</div>
      </SettingsItem>
      <SettingsItem title="AI 教学方式"><select v-model="form.teachingStyle" aria-label="AI 教学方式">
        <option value="adaptive">自适应教学</option><option value="step-by-step">分步讲解</option><option value="socratic">启发式教学</option><option value="case-based">案例教学</option><option value="direct">直接解答</option>
      </select></SettingsItem>
      <SettingsItem title="知识总结详细程度"><select v-model="form.summaryDetail" aria-label="知识总结详细程度">
        <option value="brief">简洁</option><option value="balanced">适中</option><option value="detailed">详细</option>
      </select></SettingsItem>
      <SettingsItem title="默认知识点输出格式"><select v-model="form.knowledgeFormat" aria-label="默认知识点输出格式">
        <option value="outline">分层提纲</option><option value="structured-notes">结构化笔记</option><option value="table">Markdown 表格</option><option value="qa">问答卡片</option>
      </select></SettingsItem>
      <SettingsItem title="默认复习提醒时间" :description="`新建复习任务时使用，不自动创建提醒。时区：${timeZoneLabel(form.timezone)}`"><input v-model="form.reviewTime" type="time" required aria-label="复习提醒时间" /></SettingsItem>
    </SettingsSection>
    <SettingsSection title="学习辅助" description="自动生成会使用你的默认文本模型，可能产生额外费用。">
      <SettingsItem title="自动生成知识点" description="为新解析的知识库资料、对话中转录的音频附件、云端录音总结和笔记总结提炼知识点。不会自动上传本机录音。"><button class="switch" role="switch" aria-label="自动生成知识点" :aria-checked="form.autoKnowledgePoints" @click="form.autoKnowledgePoints = !form.autoKnowledgePoints"><i /></button></SettingsItem>
      <SettingsItem title="自动生成复习建议" description="工作台根据实际学习记录生成建议，关闭后仍可手动生成。"><button class="switch" role="switch" aria-label="自动生成复习建议" :aria-checked="form.autoReviewSuggestions" @click="form.autoReviewSuggestions = !form.autoReviewSuggestions"><i /></button></SettingsItem>
    </SettingsSection>
    <footer class="settings-save-bar"><span role="status">{{ busy === 'save' ? '正在保存…' : error ? '未保存' : !valid ? '请检查目标分钟数和提醒时间' : dirty ? '有未保存的修改' : '已同步' }}</span>
      <button class="subtle-action" :disabled="conflict" @click="dialog = 'reset'">恢复默认</button><button class="save-button" :disabled="!valid || !dirty || conflict" @click="save()">{{ busy === 'save' ? '保存中…' : '立即保存' }}</button></footer>
  </fieldset>
  <SettingsSection title="个性化学习记忆" description="开关立即生效。开启后，学习偏好和相关记忆可发送给你配置的模型。关闭会停止提取和使用，保留已保存的内容。">
    <p v-if="memoryError" role="alert">{{ memoryError }}</p>
    <template v-if="memory">
      <SettingsItem :title="memory.enabled ? '记忆已开启' : '记忆已关闭'" :description="generating ? '生成中…' : statuses[memory.status]">
        <button class="switch" role="switch" aria-label="个性化学习记忆" :disabled="!!busy" :aria-checked="memory.enabled" @click="change('toggle')"><i /></button>
      </SettingsItem>
      <div class="memory-body">
        <p>{{ memory.summary || 'StudyFlow 尚未形成你的个性化记忆。你可以在对话中告诉 AI 希望记住的学习偏好，也可以手动编辑记忆摘要。' }}</p>
        <small>最近更新：{{ memory.updatedAt ? formatBusinessTime(memory.updatedAt) : '暂无' }}</small>
        <div class="memory-actions">
          <button class="subtle-action" :disabled="!!busy || !memory.enabled" @click="open('edit')">编辑摘要</button>
          <button class="subtle-action" :disabled="!!busy || generating || !memory.enabled || !memory.summary" @click="change('refresh')">更新摘要</button>
          <button class="danger-action" :disabled="!!busy" @click="open('clear')">清空记忆</button>
        </div>
      </div>
    </template>
  </SettingsSection>
  <button class="subtle-action" :disabled="!!busy" @click="load">{{ busy === 'load' ? '读取中…' : dirty ? '放弃修改并重新读取' : '重新读取' }}</button>
  <div v-if="dialog" v-overlay="closeDialog" class="settings-modal-backdrop">
    <section class="settings-modal" role="dialog" aria-modal="true" aria-labelledby="learning-dialog">
      <h3 id="learning-dialog">{{ dialog === 'edit' ? '编辑记忆摘要' : dialog === 'clear' ? '确认清空长期记忆？' : '恢复默认学习偏好？' }}</h3>
      <template v-if="dialog === 'edit'"><p>每行一条，删除的内容将不再作为长期记忆使用。请勿填写敏感信息。</p><textarea v-model="draft" rows="10" maxlength="8000" aria-label="记忆摘要" :disabled="!!busy" /></template>
      <p v-else-if="dialog === 'clear'">将删除本账号的全部长期记忆、摘要及相关建议缓存，无法撤销。不会删除历史聊天、笔记及知识库文件，原始信息仍可能存在于这些资料中。清空不会关闭后续记忆。</p>
      <p v-else>每日目标恢复为 60 分钟，并重置教学及辅助设置。记忆将关闭，已有内容不会删除。</p>
      <p v-if="memoryError && dialog !== 'reset'" role="alert">{{ memoryError }}</p>
      <div class="modal-actions"><button class="subtle-action" :disabled="!!busy" @click="closeDialog">取消</button>
        <button :class="dialog === 'clear' ? 'danger-action' : 'save-button'" :disabled="!!busy || (dialog === 'edit' && !draft.trim())" @click="dialog === 'reset' ? save(true) : change(dialog)">{{ dialog === 'clear' ? '确认清空' : '确认保存' }}</button></div>
    </section>
  </div>
</template>

<style scoped>
.learning-fields{display:grid;gap:16px;border:0;margin:0;padding:0;min-width:0}.range-setting{flex-wrap:wrap}.range-setting input[type=number]{width:80px}.memory-body{padding:12px 20px 20px}.memory-body p{white-space:pre-wrap;overflow-wrap:anywhere;line-height:1.8;max-height:300px;overflow:auto}.memory-body small{color:var(--text-soft)}.memory-actions,.settings-save-bar{display:flex;gap:10px;flex-wrap:wrap;margin-top:14px}.settings-modal textarea{width:100%;margin:12px 0;resize:vertical;color:var(--text);background:var(--app-bg);padding:12px;border:1px solid var(--line);border-radius:10px}button:disabled{opacity:.55;cursor:not-allowed}[role=alert]{color:var(--danger,#b74437)}
</style>
