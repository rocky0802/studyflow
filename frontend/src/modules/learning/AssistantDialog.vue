<script setup lang="ts">
import { computed, onBeforeUnmount, ref } from 'vue';
import LearningDialog from './LearningDialog.vue';
import GenerationFields from './GenerationFields.vue';
import PlanFields from './PlanFields.vue';
import TaskFields from './TaskFields.vue';
import { learning, type Draft, type Generation, type GenerationInput, type Plan } from './api';
import { fromWallTime, wallTime } from './time';

const props = defineProps<{ date: string; timezone: string; input: GenerationInput; generation?: Generation }>();
const emit = defineEmits<{ close: []; saved: [plan: Plan] }>();
const form = ref<GenerationInput>({ ...props.input });
const initial = JSON.stringify(form.value);
const draft = ref<Draft>();
const draftId = ref('');
const working = ref(false);
const saving = ref(false);
const cancelling = ref(false);
const error = ref('');
let active: { id: string; abort: AbortController } | undefined;
let live = true;

function show(generation: Generation) {
  draftId.value = generation.id;
  draft.value = generation.draft ? { info: { ...generation.draft.info }, tasks: generation.draft.tasks.map(t => ({
    ...t, deadline: wallTime(t.deadline, props.timezone), remindAt: t.remindAt ? wallTime(t.remindAt, props.timezone) : null
  })) } : undefined;
}
if (props.generation) show(props.generation);

const groups = computed(() => {
  const items = draft.value?.tasks ?? [];
  return [...new Set(items.map(item => item.date))].sort().map(date => ({ date, rows: items.flatMap((item, index) => item.date === date ? [{ item, index }] : []) }));
});
const keys = new WeakMap<object, number>();
let lastKey = 0;
function itemKey(item: object) { if (!keys.has(item)) keys.set(item, ++lastKey); return keys.get(item)!; }

function uuid() {
  const bytes = crypto.getRandomValues(new Uint8Array(16));
  bytes[6] = (bytes[6]! & 15) | 64; bytes[8] = (bytes[8]! & 63) | 128;
  const hex = Array.from(bytes, b => b.toString(16).padStart(2, '0')).join('');
  return `${hex.slice(0,8)}-${hex.slice(8,12)}-${hex.slice(12,16)}-${hex.slice(16,20)}-${hex.slice(20)}`;
}

async function generate() {
  if (working.value || saving.value) return;
  if (draft.value && !window.confirm('重新生成会离开当前编辑预览。之前的草稿仍可在生成记录中找到，是否继续？')) return;
  const request = { id: uuid(), abort: new AbortController() };
  active = request;
  working.value = true; error.value = '';
  try {
    const result = await learning.generate(request.id, { ...form.value, deadline: form.value.deadline || null },
      AbortSignal.any([request.abort.signal, AbortSignal.timeout(150000)]));
    if (live && active === request) show(result);
  } catch (e) { if (live && active === request) error.value = (e as Error).message; }
  finally { if (active === request) { active = undefined; working.value = false; } }
}

async function cancel() {
  const request = active;
  if (!request || cancelling.value) return;
  cancelling.value = true;
  try {
    await learning.cancel(request.id);
    if (active === request) { active = undefined; request.abort.abort(); working.value = false; }
    if (live && draftId.value === request.id) { draft.value = undefined; draftId.value = ''; }
    if (live) error.value = '已取消生成。';
  } catch (e) { if (live) error.value = `取消失败：${(e as Error).message}`; }
  finally { cancelling.value = false; }
}

async function confirm() {
  if (!draft.value || !draft.value.tasks.length || saving.value || working.value) return;
  saving.value = true; error.value = '';
  try {
    const payload = { info: draft.value.info, tasks: draft.value.tasks.map(t => ({ ...t,
      deadline: fromWallTime(t.deadline ?? '', props.timezone), remindAt: fromWallTime(t.remindAt ?? '', props.timezone)
    })) };
    const plan = await learning.confirm(draftId.value, payload);
    if (live) emit('saved', plan);
  } catch (e) { if (live) error.value = (e as Error).message; }
  finally { saving.value = false; }
}
onBeforeUnmount(() => {
  live = false;
  if (active) { void learning.cancel(active.id).catch(() => {}); active.abort.abort(); }
});
</script>

<template>
  <LearningDialog :title="draft ? '预览学习计划草稿' : form.adjustPlanId ? 'AI 调整后续学习计划' : 'AI 生成学习计划'"
    :dirty="!!draft || JSON.stringify(form) !== initial" :busy="working || saving || cancelling" @close="emit('close')" v-slot="{ close }">
    <p v-if="error" role="alert" class="learn-alert">{{ error }}</p>
    <p v-if="form.adjustPlanId" class="learn-note">确认后仅替换同一计划在新周期内尚未开始的未来任务，不改动已完成或已开始的任务。</p>
    <form class="learn-stack" @submit.prevent="generate">
      <details :open="!draft"><summary>生成设置</summary><fieldset class="learn-stack" :disabled="working || saving"><GenerationFields v-model="form" :date="date" /></fieldset></details>
      <div class="learn-row">
        <button class="learn-button" :class="{ 'learn-primary': !draft }" :disabled="working || saving || cancelling">{{ working ? '模型正在生成…' : draft ? '重新生成' : '生成草稿' }}</button>
        <button v-if="working" class="learn-button" type="button" :disabled="cancelling" @click="cancel">{{ cancelling ? '正在取消…' : '取消生成' }}</button>
        <button v-else-if="!draft" class="learn-button" type="button" @click="close">取消</button>
      </div>
    </form>
    <form v-if="draft" class="learn-stack learn-draft" @submit.prevent="confirm">
      <p class="learn-note">以下内容尚未入库。请检查每日时长和任务内容，再确认生成正式计划。</p>
      <fieldset class="learn-stack" :disabled="working || saving || cancelling">
        <PlanFields v-model="draft.info" />
        <section v-for="group in groups" :key="group.date" class="learn-stack">
          <h3>{{ group.date || '未填写日期' }} · {{ group.rows.reduce((sum, row) => sum + (Number(row.item.estimatedMinutes) || 0), 0) }} 分钟</h3>
          <details v-for="row in group.rows" :key="itemKey(row.item)" class="learn-draft-task">
            <summary>{{ row.item.title || '未命名任务' }} · {{ row.item.estimatedMinutes }} 分钟</summary>
            <div class="learn-stack"><TaskFields v-model="draft.tasks[row.index]!" :timezone="timezone" :min-date="draft.info.startDate" :max-date="draft.info.endDate" />
              <button class="learn-button" type="button" @click="draft.tasks.splice(row.index, 1)">从草稿移除</button>
            </div>
          </details>
        </section>
        <p v-if="!draft.tasks.length">草稿没有任务，请重新生成。</p>
      </fieldset>
      <div class="learn-row"><button class="learn-button learn-primary" :disabled="!draft.tasks.length || working || saving || cancelling">{{ saving ? '正在保存…' : '确认并保存计划' }}</button>
        <button class="learn-button" type="button" @click="close">关闭预览</button></div>
    </form>
  </LearningDialog>
</template>
