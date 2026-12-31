<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import { onBeforeRouteLeave, useRoute, useRouter } from 'vue-router';
import AppIcon from '@/shared/components/AppIcon.vue';
import { useTaskTimer } from '@/modules/dashboard/composables/useLearningSession';
import LearningDialog from './LearningDialog.vue';
import TaskFields from './TaskFields.vue';
import PlanFields from './PlanFields.vue';
import GenerationFields from './GenerationFields.vue';
import AssistantDialog from './AssistantDialog.vue';
import { learning, type Action, type Feedback, type Generation, type GenerationInput, type Plan, type PlanInput, type Routine, type Statistics, type Task, type TaskInput } from './api';
import { takeLearningTask } from './handoff';
import { addDays, fromWallTime, wallTime } from './time';
import './learning.css';

const route = useRoute();
const router = useRouter();
const timer = useTaskTimer();
const tabs = { today: '今日任务', all: '全部任务', calendar: '学习日历', plans: '学习计划' };
const statuses = { OPEN: '待完成', IN_PROGRESS: '进行中', COMPLETED: '已完成', CANCELLED: '已取消' };
const origins = { MANUAL: '手动创建', AI: 'AI 生成', AUTO: 'AI 自动规划' };
const priorities = { LOW: '低', NORMAL: '普通', HIGH: '高' };
const generationStates = { RUNNING: '生成中', READY: '待确认', FAILED: '生成失败', CANCELLED: '已取消', CONFIRMED: '已确认' };
const tab = ref<keyof typeof tabs>('today');
const stats = ref<Statistics>();
const statsError = ref('');
const date = computed(() => stats.value?.date || '');
const zone = computed(() => stats.value?.timezone || 'Asia/Shanghai');
const filters = ref({ keyword: '', status: '', priority: '', origin: '', from: '', to: '', sort: 'DATE' });
const selectedPlan = ref<Plan>();
const tasks = ref<Task[]>([]);
const plans = ref<Plan[]>([]);
const history = ref<Generation[]>([]);
const offset = ref(0);
const total = ref(0);
const pending = ref(false);
const error = ref('');
const actionError = ref('');
const busy = ref(false);
const dialogError = ref('');
const calendarStart = ref('');
const calendarCounts = ref<Record<string, number>>({});
const calendarDays = computed(() => calendarStart.value ? Array.from({ length: 7 }, (_, i) => addDays(calendarStart.value, i)) : []);
const calendarSelected = ref('');
const calendarTasks = computed(() => calendarSelected.value ? tasks.value.filter(t => t.date === calendarSelected.value) : tasks.value);
const dialog = ref<'task' | 'feedback' | 'plan' | 'ai' | 'routine' | ''>('');
const existingTask = ref<Task>();
const parentPlan = ref<Plan>();
const editingPlan = ref<Plan>();
const editTask = ref<TaskInput>();
const editPlan = ref<PlanInput>();
const editFeedback = ref<Feedback>();
const routine = ref<Routine>();
const aiInput = ref<GenerationInput>();
const draft = ref<Generation>();
const snapshot = ref('');
const editorValue = computed(() => editTask.value ?? editPlan.value ?? editFeedback.value ?? routine.value);
const dirty = computed(() => JSON.stringify(editorValue.value) !== snapshot.value);
let listVersion = 0;
let statVersion = 0;
let linkVersion = 0;
let calendarVersion = 0;
let live = true;
const detailId = ref('');

function dayWeek(day: string) {
  return addDays(day, -((new Date(`${day}T00:00:00Z`).getUTCDay() + 6) % 7));
}
async function refreshStats() {
  const version = ++statVersion; statsError.value = '';
  try {
    const result = await learning.stats();
    if (!live || version !== statVersion) return;
    stats.value = result;
    if (!calendarStart.value) calendarStart.value = dayWeek(result.date);
  } catch (e) { if (live && version === statVersion) statsError.value = (e as Error).message; }
}
async function load() {
  const version = ++listVersion;
  pending.value = true; error.value = '';
  tasks.value = []; plans.value = []; history.value = []; total.value = 0;
  try {
    if (tab.value === 'plans' && !selectedPlan.value) {
      const [page, records] = await Promise.all([learning.plans(offset.value), learning.generations()]);
      if (!live || version !== listVersion) return;
      plans.value = page.items; history.value = records; total.value = page.total;
    } else {
      const params: Record<string, string | number> = { ...filters.value, offset: offset.value, limit: 20 };
      if (selectedPlan.value) params.planId = selectedPlan.value.id;
      if (tab.value === 'calendar') {
        if (!calendarStart.value) return;
        params.from = calendarSelected.value || calendarStart.value;
        params.to = calendarSelected.value || addDays(calendarStart.value, 6);
      }
      const page = await learning.tasks(params, tab.value === 'today');
      if (!live || version !== listVersion) return;
      tasks.value = page.items; total.value = page.total;
      if (offset.value && offset.value >= page.total) offset.value = Math.max(0, Math.floor((page.total - 1) / 20) * 20);
    }
  } catch (e) { if (live && version === listVersion) error.value = (e as Error).message; }
  finally { if (live && version === listVersion) pending.value = false; }
}
async function refreshCalendar() {
  const version = ++calendarVersion;
  calendarCounts.value = {};
  if (tab.value !== 'calendar' || !calendarStart.value) return;
  try {
    const counts = await learning.calendar(calendarStart.value);
    if (live && version === calendarVersion) calendarCounts.value = counts;
  } catch (e) { if (live && version === calendarVersion) actionError.value = (e as Error).message; }
}
function refresh() { return Promise.all([refreshStats(), load(), refreshCalendar()]); }
function selectTab(value: keyof typeof tabs) {
  selectedPlan.value = undefined; detailId.value = ''; calendarSelected.value = '';
  filters.value = { keyword: '', status: '', priority: '', origin: '', from: '', to: '', sort: 'DATE' };
  offset.value = 0; tab.value = value;
}
const visibleCalendarStart = computed(() => tab.value === 'calendar' ? calendarStart.value : '');
const visibleCalendarDay = computed(() => tab.value === 'calendar' ? calendarSelected.value : '');
watch([tab, filters, offset, selectedPlan, visibleCalendarStart, visibleCalendarDay], (_, __, cleanup) => {
  const id = window.setTimeout(() => void load(), 180);
  cleanup(() => window.clearTimeout(id));
}, { deep: true });
watch(filters, () => { offset.value = 0; }, { deep: true });
watch([tab, calendarStart], refreshCalendar);

function baseTask(day: string): TaskInput {
  return { title: '', description: '', courseName: '', objective: '', date: day, deadline: null, estimatedMinutes: 30, priority: 'NORMAL', resources: [], remindAt: null };
}
function openTask(task?: Task, plan?: Plan, postpone = false, text?: string) {
  if (!date.value) return;
  existingTask.value = task; parentPlan.value = plan;
  editTask.value = task ? {
    title: task.todo.title, description: task.todo.description, courseName: task.courseName, objective: task.objective,
    date: task.date, estimatedMinutes: task.estimatedMinutes, priority: task.todo.priority,
    deadline: wallTime(task.todo.dueAt, zone.value), remindAt: task.remindAt ? wallTime(task.remindAt, zone.value) : null,
    resources: task.resources.map(({ kind, id }) => ({ kind, id }))
  } : baseTask(plan?.info.startDate || calendarSelected.value || date.value);
  if (text) { editTask.value.title = text.split('\n').find(s => s.trim())?.trim().slice(0, 200) || '学习任务'; editTask.value.description = text; }
  open('task');
  if (postpone) {
    const day = addDays(task!.date < date.value ? date.value : task!.date, 1);
    const days = Math.round((Date.parse(day) - Date.parse(task!.date)) / 86400000);
    const shift = (value: string | null) => value ? `${addDays(value.slice(0, 10), days)}${value.slice(10)}` : value;
    editTask.value.date = day; editTask.value.deadline = shift(editTask.value.deadline); editTask.value.remindAt = shift(editTask.value.remindAt);
  }
}
function open(kind: typeof dialog.value) {
  dialogError.value = ''; dialog.value = kind; snapshot.value = JSON.stringify(editorValue.value);
}
function close() {
  dialog.value = ''; editTask.value = editPlan.value = editFeedback.value = routine.value = undefined;
  if (route.query.action || route.query.draft || route.query.task) {
    const { action: _action, draft: _draft, task: _task, ...rest } = route.query;
    void router.replace({ query: rest });
  }
}
async function submit(run: () => Promise<unknown>) {
  if (busy.value) return;
  busy.value = true; dialogError.value = '';
  try { await run(); if (live) { close(); await refresh(); } }
  catch (e) { if (live) dialogError.value = (e as Error).message; }
  finally { busy.value = false; }
}
function saveTask() {
  void submit(() => {
    const item = editTask.value!;
    return learning.saveTask({ ...item, deadline: fromWallTime(item.deadline || '', zone.value),
      remindAt: fromWallTime(item.remindAt || '', zone.value) }, existingTask.value?.todo.id, parentPlan.value?.id);
  });
}
async function act(run: () => Promise<unknown>) {
  if (busy.value) return;
  busy.value = true; actionError.value = '';
  try { await run(); if (live) await refresh(); }
  catch (e) { if (live) actionError.value = (e as Error).message; }
  finally { busy.value = false; }
}
function transition(task: Task, action: Action) {
  const id = task.todo.id;
  void act(async () => {
    await learning.transition(id, action);
    if (!live) return;
    if (action === 'start') timer?.start(id);
    else timer?.stop(id);
  });
}
function remove(task: Task) {
  if (window.confirm(`删除「${task.todo.title}」？此操作无法撤销。`)) void act(async () => {
    await learning.removeTask(task.todo.id);
    timer?.stop(task.todo.id);
    if (detailId.value === task.todo.id) detailId.value = '';
  });
}
function openFeedback(t: Task) {
  existingTask.value = t;
  editFeedback.value = t.feedback ? { ...t.feedback } : { mastery: 3, difficulty: 3, actualMinutes: t.actualMinutes || null, gaps: '', notes: '' };
  open('feedback');
}
function saveFeedback() {
  if (!existingTask.value || !editFeedback.value) return;
  const input = editFeedback.value;
  void submit(() => learning.feedback(existingTask.value!.todo.id, { ...input, actualMinutes: typeof input.actualMinutes === 'number' ? input.actualMinutes : null }));
}
function openPlan(plan?: Plan) {
  editingPlan.value = plan;
  editPlan.value = plan ? { ...plan.info } : { title: '', objective: '', description: '', startDate: date.value, endDate: addDays(date.value, 6), dailyMinutes: stats.value?.dailyTargetMinutes || 60 };
  open('plan');
}
function savePlan() { void submit(() => learning.savePlan(editPlan.value!, editingPlan.value?.id)); }
function archive(plan: Plan) {
  if (window.confirm(`归档「${plan.info.title}」？关联任务及学习记录会保留。`)) void act(() => learning.archive(plan.id));
}
function initialAi(plan?: Plan): GenerationInput {
  return { goal: plan?.info.objective || '', direction: '', level: '', days: 7, dailyMinutes: plan?.info.dailyMinutes || stats.value?.dailyTargetMinutes || 60,
    deadline: null, modelId: plan?.modelId || null, resources: [], useHistory: false, useProfile: false, adjustPlanId: plan?.id || null };
}
function openAi(plan?: Plan, ready?: Generation) { aiInput.value = initialAi(plan); draft.value = ready; open('ai'); }
async function viewDraft(id: string) {
  const result = await learning.generation(id);
  if (!result.draft || result.status !== 'READY') throw new Error('此草稿已经确认、取消或不可用。');
  if (live) openAi(undefined, result);
}
function saved(plan: Plan) { close(); selectTab('plans'); selectedPlan.value = plan; void refresh(); }
function openRoutine() {
  void act(async () => {
    const value = await learning.routine();
    if (!live) return;
    routine.value = { ...value, time: value.time.slice(0, 5), input: value.input || initialAi() }; open('routine');
  });
}
function saveRoutine() {
  if (!routine.value) return;
  const value = { ...routine.value, input: routine.value.frequency === 'OFF' ? null : routine.value.input };
  void submit(() => learning.saveRoutine(value));
}
function showPlan(plan: Plan) { selectTab('plans'); selectedPlan.value = plan; }
function selectDay(day: string) { calendarSelected.value = calendarSelected.value === day ? '' : day; offset.value = 0; }
function moveWeek(weeks: number) { calendarStart.value = addDays(calendarStart.value, weeks * 7); calendarSelected.value = ''; offset.value = 0; }

watch(() => [route.query.status, route.query.action, route.query.task, route.query.draft], async ([status, action, task, generation]) => {
  const version = ++linkVersion;
  if (status === 'COMPLETED') { selectTab('all'); filters.value.status = 'COMPLETED'; }
  if (task && typeof task === 'string') selectTab('all');
  await refresh();
  if (!live || version !== linkVersion || dialog.value) return;
  try {
    if (typeof generation === 'string') { selectTab('plans'); await viewDraft(generation); }
    else if (typeof task === 'string') {
      const found = await learning.task(task);
      if (live && version === linkVersion) { detailId.value = task; openTask(found); }
    } else if (action === 'new') openTask(undefined, undefined, false, takeLearningTask());
    else if (action === 'ai' && date.value) openAi();
  } catch (e) { if (live && version === linkVersion) actionError.value = (e as Error).message; }
}, { immediate: true });
onBeforeRouteLeave(() => {
  if (busy.value) return false;
  if (dialog.value === 'ai') return window.confirm('确定离开学习计划编辑？已生成的草稿可从生成记录找回。');
  return !dialog.value || !dirty.value || window.confirm('有未保存的更改，确定离开？');
});
onBeforeUnmount(() => { live = false; });
</script>

<template>
  <div class="learn-page">
    <header class="learn-hero learn-between">
      <div><p class="learn-kicker">学习空间 / 学习任务</p><h1>学习任务</h1><p>把学习目标拆成可执行的任务，记录进度，再调整下一步。</p></div>
      <div class="learn-row"><button class="learn-button" :disabled="!date" @click="openAi()"><AppIcon name="brain" :size="17" /> AI 生成计划</button>
        <button class="learn-button learn-primary" :disabled="!date" @click="openTask()"><AppIcon name="plus" :size="17" /> 新建任务</button></div>
    </header>
    <p v-if="statsError" class="learn-alert" role="alert">今日统计获取失败：{{ statsError }} <button class="learn-button" @click="refreshStats">重试</button></p>
    <section v-else-if="stats" class="learn-metrics" aria-label="今日任务统计">
      <article><small>今日任务</small><strong>{{ stats.todayTotal }}</strong><span>{{ stats.date }} · {{ zone }}</span></article>
      <article><small>今日已完成</small><strong>{{ stats.todayCompleted }}</strong><span>累计完成 {{ stats.totalCompleted }} 项</span></article>
      <article><small>今日待完成</small><strong>{{ stats.todayPending + stats.todayInProgress }}</strong><span>进行中 {{ stats.todayInProgress }} 项</span></article>
      <article><small>今日完成率</small><strong>{{ stats.todayCompletionRate }}%</strong><progress :value="stats.todayCompletionRate" max="100" aria-label="今日任务完成率" /></article>
    </section>
    <p v-else role="status" class="learn-note">正在获取今日统计…</p>
    <section class="learn-panel">
      <nav class="learn-tabs" aria-label="学习任务视图"><button v-for="(label, key) in tabs" :key="key" :aria-pressed="tab === key" @click="selectTab(key)">{{ label }}</button></nav>
      <p v-if="actionError" class="learn-alert" role="alert">{{ actionError }}</p>
      <p v-if="error" class="learn-alert" role="alert">获取失败：{{ error }} <button class="learn-button" @click="load">重试</button></p>
      <template v-if="tab === 'plans' && !selectedPlan">
        <div class="learn-row learn-between"><h2>学习计划</h2><div class="learn-row">
          <button class="learn-button" :disabled="!date || busy" @click="openRoutine">提醒与自动规划</button><button class="learn-button" :disabled="!date" @click="openPlan()">新建计划</button>
        </div></div>
        <p v-if="!plans.length && !pending && !error" class="learn-note">暂无正式学习计划。你可以手动创建，或先生成 AI 草稿。</p>
        <article v-for="plan in plans" :key="plan.id" class="learn-card learn-stack">
          <div class="learn-row learn-between"><h3>{{ plan.info.title }}</h3><span class="learn-chip">{{ origins[plan.origin] }} · {{ plan.status === 'ACTIVE' ? '有效' : '已归档' }}</span></div>
          <p>{{ plan.info.objective }}</p><p v-if="plan.info.description" class="learn-note">{{ plan.info.description }}</p>
          <small>{{ plan.info.startDate }} 至 {{ plan.info.endDate }} · 每日 {{ plan.info.dailyMinutes }} 分钟</small>
          <div class="learn-row"><button class="learn-button" @click="showPlan(plan)">查看任务</button>
            <template v-if="plan.status === 'ACTIVE'"><button class="learn-button" @click="openPlan(plan)">编辑</button><button class="learn-button" @click="openAi(plan)">AI 调整后续</button><button class="learn-button" :disabled="busy" @click="archive(plan)">归档</button></template></div>
        </article>
        <h3>生成记录</h3>
        <p v-if="!history.length && !pending && !error" class="learn-note">暂无生成记录。</p>
        <article v-for="record in history" :key="record.id" class="learn-card learn-row learn-between">
          <div class="learn-stack"><strong>{{ origins[record.origin] }} · {{ generationStates[record.status] }}</strong><small>{{ wallTime(record.createdAt, zone).replace('T', ' ') }} · {{ record.modelId || '未选择模型' }}</small></div>
          <button v-if="record.status === 'READY'" class="learn-button" :disabled="busy" @click="act(() => viewDraft(record.id))">预览草稿</button>
          <button v-else-if="record.status === 'RUNNING'" class="learn-button" :disabled="busy" @click="act(() => learning.cancel(record.id))">取消生成</button>
        </article>
      </template>
      <template v-else>
        <div v-if="selectedPlan" class="learn-row learn-between"><h2>{{ selectedPlan.info.title }}</h2><div class="learn-row">
          <button class="learn-button" @click="selectTab('plans')">返回计划</button><button v-if="selectedPlan.status === 'ACTIVE'" class="learn-button" :disabled="!date" @click="openTask(undefined, selectedPlan)">添加计划任务</button>
        </div></div>
        <div class="learn-filters" aria-label="任务筛选">
          <label>搜索 <input v-model="filters.keyword" type="search" maxlength="200" placeholder="任务 / 描述 / 课程" /></label>
          <label>状态 <select v-model="filters.status"><option value="">全部</option><option v-for="(label, key) in statuses" :key="key" :value="key">{{ label }}</option></select></label>
          <label>优先级 <select v-model="filters.priority"><option value="">全部</option><option v-for="(label, key) in priorities" :key="key" :value="key">{{ label }}</option></select></label>
          <label>来源 <select v-model="filters.origin"><option value="">全部</option><option v-for="(label, key) in origins" :key="key" :value="key">{{ label }}</option></select></label>
          <label>排序 <select v-model="filters.sort"><option value="DATE">计划日期</option><option value="DEADLINE">截止时间</option><option value="PRIORITY">优先级</option><option value="RECENT">最近创建</option></select></label>
          <template v-if="tab === 'all' || selectedPlan"><label>开始日期 <input v-model="filters.from" type="date" /></label><label>结束日期 <input v-model="filters.to" type="date" :min="filters.from" /></label></template>
        </div>
        <div v-if="tab === 'calendar' && calendarDays.length" class="learn-stack">
          <div class="learn-row learn-between"><button class="learn-button" @click="moveWeek(-1)">上一周</button><strong>{{ calendarDays[0] }} 至 {{ calendarDays[6] }}</strong><button class="learn-button" @click="moveWeek(1)">下一周</button></div>
          <div class="learn-week"><button v-for="(day, i) in calendarDays" :key="day" :aria-pressed="calendarSelected === day" :aria-current="date === day ? 'date' : undefined" @click="selectDay(day)">
            <small>周{{ ['一','二','三','四','五','六','日'][i] }}</small><strong>{{ day.slice(8) }}</strong><span v-if="calendarCounts[day]" :aria-label="`${calendarCounts[day]} 项有效任务`" class="learn-dot" />
          </button></div>
        </div>
        <p v-if="!calendarTasks.length && !pending && !error" class="learn-note">{{ tab === 'today' && stats?.todayTotal === 0 && !filters.status && !filters.keyword && !filters.origin && !filters.priority ? '今日暂无学习任务' : '没有匹配的学习任务' }}</p>
        <article v-for="task in calendarTasks" :key="task.todo.id" class="learn-card learn-stack" :class="{ 'learn-highlight': task.todo.id === detailId }">
          <div class="learn-row learn-between"><h3>{{ task.todo.title }}</h3><span class="learn-chip">{{ task.overdue ? '已逾期 · ' : '' }}{{ statuses[task.todo.status] }}</span></div>
          <p v-if="task.todo.description" class="learn-description">{{ task.todo.description }}</p>
          <small>{{ task.courseName || '未指定课程' }} · {{ task.date }} · {{ origins[task.origin] }} · 优先级 {{ priorities[task.todo.priority] }}</small>
          <small>预计 {{ task.estimatedMinutes }} 分钟 · 实际 {{ task.actualMinutes }} 分钟<span v-if="task.todo.dueAt"> · 截止 {{ wallTime(task.todo.dueAt, zone).replace('T', ' ') }}</span></small>
          <div v-if="task.resources.length" class="learn-row"><RouterLink v-for="resource in task.resources" :key="`${resource.kind}:${resource.id}`" class="learn-chip"
            :to="resource.kind === 'NOTE' ? { name: 'note-detail', params: { noteId: resource.id } } : {
              name: 'knowledge-detail', params: { knowledgeId: resource.baseId || resource.id },
              query: resource.kind === 'DOCUMENT' ? { doc: resource.id } : {},
            }">{{ resource.label }}</RouterLink></div>
          <div class="learn-row" data-learning-control>
            <button v-if="task.todo.status === 'OPEN'" class="learn-button learn-primary" :disabled="busy" @click="transition(task, 'start')">开始学习</button>
            <template v-if="task.todo.status === 'IN_PROGRESS'">
              <span v-if="timer?.activeId() === task.todo.id" role="status" class="learn-chip">有效学习计时中</span>
              <button v-else class="learn-button learn-primary" :disabled="busy" @click="timer?.start(task.todo.id)">继续计时</button>
              <button class="learn-button" :disabled="busy" @click="transition(task, 'pause')">暂停</button>
            </template>
            <button v-if="task.todo.status === 'OPEN' || task.todo.status === 'IN_PROGRESS'" class="learn-button" :disabled="busy" @click="transition(task, 'complete')">完成</button>
            <button v-else class="learn-button" :disabled="busy" @click="transition(task, 'reopen')">{{ task.todo.status === 'COMPLETED' ? '取消完成' : '恢复任务' }}</button>
            <button v-if="task.todo.status === 'COMPLETED'" class="learn-button" @click="openFeedback(task)">{{ task.feedback ? '编辑反馈' : '学习反馈' }}</button>
            <details class="learn-menu"><summary>更多操作</summary><div class="learn-row">
              <button class="learn-button" :disabled="busy || !date" @click="openTask(task)">编辑</button>
              <button v-if="task.todo.status === 'OPEN' || task.todo.status === 'IN_PROGRESS'" class="learn-button" :disabled="busy || !date" @click="openTask(task, undefined, true)">延期</button>
              <button v-if="task.todo.status === 'OPEN' || task.todo.status === 'IN_PROGRESS'" class="learn-button" :disabled="busy" @click="transition(task, 'cancel')">取消任务</button>
              <button class="learn-button learn-danger" :disabled="busy" @click="remove(task)">删除</button>
            </div></details>
          </div>
        </article>
      </template>
      <p v-if="pending" role="status" class="learn-note">正在加载…</p>
      <div v-else-if="total > 20 || offset" class="learn-row learn-between">
        <button class="learn-button" :disabled="offset === 0" @click="offset -= 20">上一页</button><span>第 {{ offset / 20 + 1 }} 页 · 共 {{ total }} 项</span>
        <button class="learn-button" :disabled="offset + 20 >= total" @click="offset += 20">下一页</button>
      </div>
    </section>

    <AssistantDialog v-if="dialog === 'ai' && aiInput" :input="aiInput" :generation="draft" :date="date" :timezone="zone" @close="close" @saved="saved" />
    <LearningDialog v-else-if="dialog && editorValue" :title="dialog === 'task' ? existingTask ? '编辑学习任务' : '新建学习任务' : dialog === 'plan' ? '编辑学习计划' : dialog === 'feedback' ? '学习反馈' : '提醒与自动规划'"
      :busy="busy" :dirty="dirty" @close="close" v-slot="{ close: cancel }">
      <p v-if="dialogError" class="learn-alert" role="alert">{{ dialogError }}</p>
      <form class="learn-stack" @submit.prevent="dialog === 'task' ? saveTask() : dialog === 'plan' ? savePlan() : dialog === 'feedback' ? saveFeedback() : saveRoutine()">
        <fieldset class="learn-stack" :disabled="busy">
          <TaskFields v-if="dialog === 'task' && editTask" v-model="editTask" :timezone="zone" :resources="existingTask?.resources" :min-date="parentPlan?.info.startDate" :max-date="parentPlan?.info.endDate" />
          <PlanFields v-else-if="dialog === 'plan' && editPlan" v-model="editPlan" />
          <template v-else-if="dialog === 'feedback' && editFeedback">
            <div class="learn-fields"><label>掌握程度（1-5） <input v-model.number="editFeedback.mastery" type="number" min="1" max="5" required /></label>
              <label>学习难度（1-5） <input v-model.number="editFeedback.difficulty" type="number" min="1" max="5" required /></label>
              <label>实际学习分钟 <input v-model.number="editFeedback.actualMinutes" type="number" min="0" max="1440" /></label></div>
            <label>未理解的知识点 <textarea v-model="editFeedback.gaps" maxlength="500" rows="2" /></label><label>学习心得 <textarea v-model="editFeedback.notes" maxlength="1000" rows="3" /></label>
            <small>反馈不会改写学习时长记录。</small>
          </template>
          <template v-else-if="dialog === 'routine' && routine">
            <label class="learn-check"><input v-model="routine.dailyDigest" type="checkbox" /> 在消息中心接收每日任务提醒</label>
            <label>AI 自动规划 <select v-model="routine.frequency"><option value="OFF">关闭</option><option value="DAILY">每天</option><option value="WEEKLY">每周一</option></select></label>
            <label>执行时间（{{ zone }}） <input v-model="routine.time" type="time" required /></label>
            <template v-if="routine.frequency !== 'OFF' && routine.input"><p class="learn-note">自动规划只生成草稿。确认后才创建正式任务。</p><GenerationFields v-model="routine.input" :date="date" recurring /></template>
          </template>
        </fieldset>
        <div class="learn-row"><button class="learn-button learn-primary" :disabled="busy">{{ busy ? '保存中…' : '确认保存' }}</button><button type="button" class="learn-button" :disabled="busy" @click="cancel">取消</button></div>
      </form>
    </LearningDialog>
  </div>
</template>
