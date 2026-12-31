<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import { wallAt, wallToInstant } from '@/modules/scheduler/utils/schedule.utils';
import { workspace, type Overview, type Reminder, type Todo, type TodoInput } from '../api/workspace';
import { useTaskTimer } from '../composables/useLearningSession';
import { message } from '../utils/format';

const props = defineProps<{ overview: Overview; reload: () => Promise<boolean> }>();
const emit = defineEmits<{ openReminder: [taskId: string] }>();
const timer = useTaskTimer();
const today = computed(() => props.overview.welcome.date);
const zone = computed(() => props.overview.welcome.timezone);
const date = ref(today.value);
const overdue = ref(false);
const offset = ref(0);
const tasks = ref(props.overview.todos);
const reminders = ref<Reminder[]>([]);
const loadingReminders = ref(false);
const reminderError = ref('');
const retryReminders = ref(0);
const draft = ref<(TodoInput & { id?: string })>();
const busy = ref(false);
const error = ref('');
const priorities = { HIGH: '高优先级', NORMAL: '普通', LOW: '低优先级' };
const statuses = { OPEN: '待完成', IN_PROGRESS: '进行中', COMPLETED: '已完成', CANCELLED: '已取消' };
const editing = computed(() => tasks.value.find(task => task.id === draft.value?.id));

function local(value: string) {
  const w = wallAt(Date.parse(value), zone.value);
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${w.year}-${pad(w.month)}-${pad(w.day)}T${pad(w.hour)}:${pad(w.minute)}`;
}

async function load(page = 0, freshOverview = false) {
  busy.value = true;
  error.value = '';
  tasks.value = [];
  offset.value = page;
  try {
    tasks.value = freshOverview && !overdue.value && date.value === today.value && !page
      ? props.overview.todos : await workspace.todos(date.value, overdue.value, page);
  } catch (e) { error.value = message(e); }
  finally { busy.value = false; }
}

watch(today, (current, previous) => { if (date.value === previous) date.value = current; });
watch(() => props.overview, () => {
  if (!busy.value && !overdue.value && date.value === today.value && offset.value === 0) tasks.value = props.overview.todos;
});

watch([date, overdue, offset, () => props.overview, retryReminders], async (_, previous, onCleanup) => {
  let active = true;
  let timer: number | undefined;
  onCleanup(() => { active = false; window.clearTimeout(timer); });
  if (previous[0] !== date.value || overdue.value || offset.value) reminders.value = [];
  reminderError.value = '';
  loadingReminders.value = !overdue.value && !offset.value && !!date.value;
  if (!loadingReminders.value) return;
  try {
    const rows = await workspace.reminders(date.value);
    if (!active) return;
    reminders.value = rows;
    if (date.value === today.value && rows.length) {
      const delay = Date.parse(rows[0].scheduledAt) - Date.now();
      timer = window.setTimeout(() => retryReminders.value++, Math.max(15000, delay + 1000));
    }
  } catch (e) {
    if (active) { reminders.value = []; reminderError.value = message(e); }
  } finally { if (active) loadingReminders.value = false; }
}, { immediate: true });

function edit(todo?: Todo) {
  error.value = '';
  draft.value = todo ? {
    id: todo.id, title: todo.title, description: todo.description, priority: todo.priority,
    scheduledAt: local(todo.scheduledAt), dueAt: todo.dueAt ? local(todo.dueAt) : null,
    sourceType: todo.sourceType, sourceId: todo.sourceId
  } : {
    title: '', description: '', priority: 'NORMAL', sourceType: null, sourceId: null,
    scheduledAt: `${date.value}T${local(new Date().toISOString()).slice(11)}`, dueAt: null
  };
}

async function mutate(action: () => Promise<unknown>, savedDate?: string) {
  busy.value = true;
  error.value = '';
  try {
    await action();
    if (savedDate) {
      draft.value = undefined;
      date.value = savedDate;
      overdue.value = false;
    }
    const refreshed = await props.reload();
    await load(savedDate || tasks.value.length === 1 ? 0 : offset.value, refreshed);
  } catch (e) { error.value = message(e); }
  finally { busy.value = false; }
}

function submit() {
  if (!draft.value || busy.value) return;
  const { id, scheduledAt, dueAt, ...input } = draft.value;
  const start = wallToInstant(scheduledAt, zone.value);
  const due = dueAt ? wallToInstant(dueAt, zone.value) : null;
  if (start == null || (dueAt && due == null)) { error.value = '请检查计划时间与截止时间。'; return; }
  if (due != null && due < start) { error.value = '截止时间不能早于计划时间。'; return; }
  void mutate(() => workspace.save(id, { ...input, scheduledAt: new Date(start).toISOString(),
    dueAt: due == null ? null : new Date(due).toISOString() }), scheduledAt.slice(0, 10));
}

function remove(todo: Todo) {
  if (window.confirm(`删除待办“${todo.title}”？`)) void mutate(async () => {
    await workspace.remove(todo.id);
    timer?.stop(todo.id);
  });
}

function changeStatus(todo: Todo, status: Todo['status']) {
  if (!busy.value) void mutate(async () => {
    await workspace.setStatus(todo.id, status);
    if (status !== 'IN_PROGRESS') timer?.stop(todo.id);
  });
}
</script>

<template>
  <article class="panel task-panel">
    <div class="panel-heading">
      <div><h3>{{ overdue ? '逾期待办' : date === today ? '今日待办' : '学习待办' }}</h3><p>完成计划，保持学习节奏</p></div>
      <button class="text-button" :disabled="busy || !!draft" @click="overdue = !overdue; date = today; load()">{{ overdue ? '返回今日' : '查看逾期' }}</button>
    </div>
    <form v-if="draft" class="workspace-editor" @submit.prevent="submit">
      <input v-model.trim="draft.title" aria-label="待办标题" required maxlength="200" placeholder="学习任务" />
      <textarea v-model="draft.description" aria-label="任务说明" maxlength="1000" placeholder="任务说明（可选）" />
      <label>计划时间 · {{ zone }}<input v-model="draft.scheduledAt" type="datetime-local" required /></label>
      <label>截止时间（可选）<input v-model="draft.dueAt" type="datetime-local" /></label>
      <select v-model="draft.priority" aria-label="优先级"><option v-for="(label, key) in priorities" :key="key" :value="key">{{ label }}</option></select>
      <div class="workspace-editor-actions">
        <button class="text-button" :disabled="busy || !draft.title" type="submit">{{ busy ? '处理中…' : '保存' }}</button>
        <button class="text-button" :disabled="busy" type="button" @click="draft = undefined; error = ''">关闭编辑</button>
      </div>
      <div v-if="editing" class="workspace-editor-actions">
        <span>{{ statuses[editing.status] }}</span>
        <button v-if="editing.status === 'OPEN'" class="text-button" type="button" :disabled="busy" @click="changeStatus(editing, 'IN_PROGRESS')">开始任务</button>
        <button v-if="editing.status === 'CANCELLED' || editing.status === 'IN_PROGRESS'" class="text-button" type="button" :disabled="busy" @click="changeStatus(editing, 'OPEN')">恢复为待完成</button>
        <button v-if="editing.status !== 'CANCELLED'" class="text-button" type="button" :disabled="busy" @click="changeStatus(editing, 'CANCELLED')">取消任务</button>
      </div>
    </form>
    <template v-else>
      <input v-if="!overdue" v-model="date" type="date" aria-label="待办日期" :disabled="busy" @change="date ||= today; load()" />
      <div class="task-list">
        <div v-for="reminder in reminders" :key="`reminder-${reminder.taskId}`" class="task-row">
          <AppIcon name="clock" :size="17" />
          <button class="task-copy" title="查看定时任务" @click="emit('openReminder', reminder.taskId)">
            <strong>{{ reminder.title }}</strong><small>{{ local(reminder.scheduledAt).slice(11) }} · 定时提醒</small>
          </button>
          <button class="text-button" @click="emit('openReminder', reminder.taskId)">查看</button>
        </div>
        <div v-for="task in tasks" :key="task.id" class="task-row" :class="{ completed: task.status === 'COMPLETED' }">
          <button class="custom-check" role="checkbox" :aria-label="task.title" :aria-checked="task.status === 'COMPLETED'" :disabled="busy || task.status === 'CANCELLED'" @click="changeStatus(task, task.status === 'COMPLETED' ? 'OPEN' : 'COMPLETED')">
            <AppIcon v-if="task.status === 'COMPLETED'" name="check" :size="13" />
          </button>
          <button class="task-copy" :disabled="busy" :title="task.description || '编辑待办'" @click="edit(task)">
            <strong>{{ task.title }}</strong><small>{{ local(task.scheduledAt).slice(overdue ? 5 : 11).replace('T', ' ') }} · {{ priorities[task.priority] }}</small>
            <small>{{ statuses[task.status] }}{{ overdue ? ' · 已逾期' : '' }}</small>
            <small v-if="task.dueAt">截止 {{ local(task.dueAt).replace('T', ' ') }}</small>
            <small v-if="task.completedAt">完成 {{ local(task.completedAt).replace('T', ' ') }}</small>
          </button>
          <button class="text-button" :disabled="busy" @click="edit(task)">编辑</button>
          <button class="text-button" :disabled="busy" @click="remove(task)">删除</button>
        </div>
      </div>
      <p v-if="reminderError" role="alert">定时提醒加载失败：{{ reminderError }} <button class="text-button" @click="retryReminders++">重试</button></p>
      <p v-if="busy || (loadingReminders && !tasks.length && !reminders.length)" class="intro-copy">正在同步…</p>
      <p v-else-if="!tasks.length && !reminders.length && !error && !reminderError" class="intro-copy">{{ offset ? '没有更多待办' : overdue ? '暂无逾期待办' : '暂无学习计划' }}</p>
      <button v-if="offset" class="text-button" :disabled="busy" @click="load(offset - 20)">上一页</button>
      <button v-if="tasks.length === 20" class="text-button" :disabled="busy" @click="load(offset + 20)">下一页</button>
      <button v-if="!overdue" class="add-task" :disabled="busy" @click="edit()"><AppIcon name="plus" :size="15" /> 添加学习任务</button>
    </template>
    <p v-if="error" role="alert">{{ error }} <button v-if="!draft" class="text-button" @click="load(offset)">重新加载</button></p>
  </article>
</template>
