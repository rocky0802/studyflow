<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref, watch, type CSSProperties } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import AppIcon from '@/shared/components/AppIcon.vue';
import { timeZoneLabel, formatBusinessTime } from '@/shared/utils/businessTime';
import TaskStatistics from '../components/TaskStatistics.vue';
import TaskFormDrawer from '../components/TaskFormDrawer.vue';
import TaskTemplateDialog from '../components/TaskTemplateDialog.vue';
import TaskCalendar from '../components/TaskCalendar.vue';
import ExecutionDetailDrawer from '../components/ExecutionDetailDrawer.vue';
import { useScheduledTasks } from '../composables/useScheduledTasks';
import { tasksApi } from '../api/tasks';
import { taskTemplates } from '../mocks/tasks';
import { executionLabels, scheduleLabels, taskTypeLabels, triggerLabels, type ScheduledTask, type TaskExecution, type TaskTemplate } from '../types/tasks';
import '../styles/tasks.css';
function state(task:ScheduledTask){
  return ({COMPLETED:'已完成',EXPIRED:'已过期',FAILED:'执行失败',RUNNING:'执行中',RETRYING:'等待重试',ENABLED:'已启用',PAUSED:'已暂停'})[task.scheduleStatus || (task.enabled?'ENABLED':'PAUSED')];
}
function canToggle(task:ScheduledTask){return !task.scheduleStatus || ['PAUSED','ENABLED'].includes(task.scheduleStatus);}
const { tasks, executions, statistics, loading, busy, error, query, total, totalPages, refresh, refreshExecutions, mutate } = useScheduledTasks();
const tab = ref<'list' | 'calendar' | 'executions'>('list');
const view = ref<'table' | 'card'>('table');
const showForm = ref(false); const editing = ref<ScheduledTask>(); const template = ref<TaskTemplate>(); const showTemplates = ref(false);
const selectedIds = ref<string[]>([]); const menuId = ref(''); const notice = ref(''); const selectedExecution = ref<TaskExecution>();
const activeTask = computed(() => tasks.value.find(task => task.id === menuId.value));
const actionMenu = ref<HTMLElement>();
const menuStyle = ref<CSSProperties>({});
let menuAnchor: HTMLElement | null = null;

function closeMenu() {
  menuId.value = '';
  menuAnchor = null;
}
async function openMenu(id: string, event: MouseEvent) {
  if (menuId.value === id) { closeMenu(); return; }
  const anchor = event.currentTarget as HTMLElement;
  menuAnchor = anchor;
  menuStyle.value = { visibility: 'hidden', top: '0px', left: '0px' };
  menuId.value = id;
  await nextTick();
  const menu = actionMenu.value;
  if (!menu || menuAnchor !== anchor) return;
  const rect = anchor.getBoundingClientRect();
  const margin = 8;
  const { clientWidth, clientHeight } = document.documentElement;
  const below = Math.max(0, clientHeight - rect.bottom - margin * 2);
  const above = Math.max(0, rect.top - margin * 2);
  const up = below < menu.offsetHeight && above > below;
  const maxHeight = up ? above : below;
  const height = Math.min(menu.offsetHeight, maxHeight);
  const left = Math.max(margin, Math.min(rect.right - menu.offsetWidth, clientWidth - menu.offsetWidth - margin));
  const top = up ? rect.top - margin - height : rect.bottom + margin;
  menuStyle.value = { left: `${left}px`, top: `${top}px`, maxHeight: `${maxHeight}px` };
}
function dismissOutside(event: PointerEvent) {
  const target = event.target as Node;
  if (!menuAnchor?.contains(target) && !actionMenu.value?.contains(target)) closeMenu();
}
function dismissOnScroll(event: Event) {
  if (event.target !== actionMenu.value) closeMenu();
}
function dismissOnEscape(event: KeyboardEvent) {
  if (event.key === 'Escape' && menuId.value) {
    menuAnchor?.focus();
    closeMenu();
  }
}
const executionSearch = ref(''); const executionStatus = ref(''); const statusFilter = computed(() => query.status || ''); const filteredExecutions = computed(() => executions.value);
let searchTimer = 0;
watch(() => query.search, () => { window.clearTimeout(searchTimer); searchTimer = window.setTimeout(() => { query.page = 1; void refresh(); }, 280); });
watch([executionSearch, executionStatus], () => { void refreshExecutions({ search: executionSearch.value, status: executionStatus.value }); });
watch([tab, view, tasks, loading], closeMenu);
onMounted(async () => {
  document.addEventListener('pointerdown', dismissOutside);
  document.addEventListener('keydown', dismissOnEscape);
  window.addEventListener('scroll', dismissOnScroll, true);
  window.addEventListener('resize', closeMenu);
  await refresh();
  await refreshExecutions();
});
onUnmounted(() => {
  window.clearTimeout(searchTimer);
  document.removeEventListener('pointerdown', dismissOutside);
  document.removeEventListener('keydown', dismissOnEscape);
  window.removeEventListener('scroll', dismissOnScroll, true);
  window.removeEventListener('resize', closeMenu);
});
const route=useRoute(), router=useRouter();
watch(()=>route.query.task,async id=>{
  if(typeof id!=='string'||!/^[-\w]{1,36}$/.test(id)) return;
  try { const task=await tasksApi.get(id);if(route.query.task===id) edit(task); }
  catch { notify('关联任务已删除或不可访问'); }
  if(route.query.task===id) await router.replace({query:{...route.query,task:undefined}});
},{immediate:true});
function setStat(key: 'all' | 'enabled' | 'paused' | 'failed') { query.status = key === 'all' ? '' : key; query.page = 1; void refresh(); }
function create(taskTemplate?: TaskTemplate) { editing.value = undefined; template.value = taskTemplate; showTemplates.value = false; showForm.value = true; }
const report = ref<ScheduledTask>();
function edit(task: ScheduledTask) {
  closeMenu();
  if (task.type === 'weekly_report') { report.value = task; return; }
  editing.value = task; template.value = undefined; showForm.value = true;
}
function notify(message: string) { notice.value = message; window.setTimeout(() => { notice.value = ''; }, 2600); }
async function save(task: Partial<ScheduledTask>) { if (await mutate(() => tasksApi.save(task))) { showForm.value = false; notify(task.id ? '任务已更新' : '任务已创建'); } }
async function toggle(task: ScheduledTask) { closeMenu(); if (await mutate(() => tasksApi.setStatus(task.id, !task.enabled))) report.value = undefined; }
async function run(id: string) { closeMenu(); if (await mutate(() => tasksApi.run(id))) { notify('已提交手动执行，请在执行记录中查看结果'); await refreshExecutions(); } }
async function remove(task: ScheduledTask) { closeMenu(); if (window.confirm(`确定删除“${task.name}”吗？删除后无法恢复。`) && await mutate(() => tasksApi.remove(task.id))) report.value = undefined; }
async function duplicate(task: ScheduledTask) { closeMenu(); await mutate(() => tasksApi.duplicate(task.id)); }
async function batch(action: 'enable' | 'pause' | 'delete') { if (!selectedIds.value.length) return; if (action === 'delete' && !window.confirm(`确定删除选中的 ${selectedIds.value.length} 个任务吗？`)) return; await mutate(() => tasksApi.batch(selectedIds.value, action)); selectedIds.value = []; }
function selectAll(event: Event) { selectedIds.value = (event.target as HTMLInputElement).checked ? tasks.value.map(task => task.id) : []; }
function clearFilters() { query.search = ''; query.type = ''; query.status = ''; query.page = 1; void refresh(); }
function executionRerun(id: string) { selectedExecution.value = undefined; void run(id); }
function typeIcon(type: ScheduledTask['type']) {
  return ({ reminder: 'bell', weekly_report: 'book', ai: 'brain', review: 'book', knowledge: 'book', qqbot: 'message', custom: 'wrench' } as const)[type];
}
</script>
<template>
<div class="tasks-page">
  <header class="tasks-head">
      <div><p class="tasks-kicker">AUTOMATION WORKSPACE</p><h2>定时任务</h2><p>管理学习提醒、AI 自动化任务与周期执行计划。</p></div>
      <div class="tasks-actions">
      <button class="task-button" type="button" @click="showTemplates = true"><AppIcon name="file" :size="16" />任务模板</button>
      <button class="task-button task-button-primary" type="button" @click="create()"><AppIcon name="plus" :size="16" />创建任务</button></div></header>
  <div v-if="notice" class="task-toast" role="status">{{ notice }}</div><TaskStatistics :statistics="statistics" :selected="statusFilter" @select="setStat" />
  <section class="tasks-panel"><nav class="tasks-tabs">
      <button :class="{ active: tab === 'list' }" type="button" @click="tab = 'list'">任务列表</button>
      <button :class="{ active: tab === 'calendar' }" type="button" @click="tab = 'calendar'">日历视图</button>
      <button :class="{ active: tab === 'executions' }" type="button" @click="tab = 'executions'; refreshExecutions()">执行记录</button></nav>
    <template v-if="tab === 'list'">
      <div class="tasks-toolbar">
      <div class="task-search"><AppIcon name="search" :size="15" /><input v-model="query.search" type="search" placeholder="搜索任务名称或描述" /></div><select v-model="query.type" @change="query.page = 1; refresh()"><option value="">全部类型</option><option v-for="(label,key) in taskTypeLabels" :key="key" :value="key">{{ label }}</option></select><select v-model="query.status" @change="query.page = 1; refresh()"><option value="">全部状态</option><option value="enabled">已启用</option><option value="paused">已暂停</option><option value="failed">执行失败</option></select>
      <button class="task-icon-button" type="button" aria-label="刷新" :disabled="loading" @click="refresh"><AppIcon name="refresh" :size="16" /></button>
      <div class="task-view-toggle">
      <button :class="{ active: view === 'table' }" type="button" aria-label="列表视图" @click="view = 'table'"><AppIcon name="list" :size="15" /></button>
      <button :class="{ active: view === 'card' }" type="button" aria-label="卡片视图" @click="view = 'card'"><AppIcon name="grid" :size="15" /></button></div></div>
    <div v-if="selectedIds.length" class="task-batch-bar">
      <span>已选 {{ selectedIds.length }} 项</span>
      <button type="button" @click="batch('enable')">批量启用</button>
      <button type="button" @click="batch('pause')">批量暂停</button>
      <button class="danger-text" type="button" @click="batch('delete')">批量删除</button></div>
      <div v-if="error" class="task-error" role="alert">{{ error }}<button class="task-button" type="button" @click="refresh">重试</button></div>
      <div v-if="loading" class="task-loading"><i v-for="index in 5" :key="index"></i></div>
    <div v-else-if="!tasks.length" class="task-empty task-list-empty"><AppIcon name="clock" :size="28" /><strong>{{ query.search || query.type || query.status ? '没有匹配的任务' : '还没有定时任务' }}</strong><p>{{ query.search || query.type || query.status ? '调整筛选条件后再试。' : '创建第一个任务，开始安排你的学习流程。' }}</p>
      <button class="task-button task-button-primary" type="button" @click="query.search || query.type || query.status ? clearFilters() : create()">{{ query.search || query.type || query.status ? '清除筛选' : '创建任务' }}</button></div>
    <template v-else-if="view === 'table'">
      <div class="task-table-wrap task-list-viewport"><table class="task-table">
      <thead>
      <tr><th><input type="checkbox" :checked="selectedIds.length === tasks.length" @change="selectAll" /></th><th>任务名称</th><th>类型</th><th>执行周期</th><th>下次执行</th><th>最近结果</th><th>状态</th><th>操作</th></tr></thead>
      <tbody>
      <tr v-for="task in tasks" :key="task.id">
      <td><input v-model="selectedIds" type="checkbox" :value="task.id" /></td>
      <td>
      <div class="task-name-cell">
      <span class="task-type-icon"><AppIcon :name="typeIcon(task.type)" :size="16" /></span>
      <span><strong>{{ task.name }}</strong><small>{{ task.description || '暂无描述' }}</small></span></div></td>
      <td>{{ taskTypeLabels[task.type] }}</td>
      <td>{{ task.scheduleType === 'daily' ? `每天 ${task.runTime}` : task.scheduleType === 'weekly' ? `每周 ${task.weekdays?.join('、')}` : scheduleLabels[task.scheduleType] }}</td>
      <td :title="timeZoneLabel(task.timezone)">{{ formatBusinessTime(task.nextRunAt, 'short', task.timezone) }}</td>
      <td>
      <span v-if="task.lastRunStatus" class="task-status" :class="`status-${task.lastRunStatus}`">{{ executionLabels[task.lastRunStatus] }}</span>
      <span v-else class="task-muted">尚未执行</span></td>
      <td>
      <button v-if="canToggle(task)" class="task-switch" :class="{ on: task.enabled }" type="button" role="switch" :aria-label="state(task)" :aria-checked="task.enabled" :disabled="busy" @click="toggle(task)"></button><span v-else>{{state(task)}}</span></td>
      <td>
      <div class="task-row-actions">
      <button v-if="task.type!=='weekly_report'" class="task-icon-button" type="button" aria-label="立即执行" :disabled="busy" @click="run(task.id)"><AppIcon name="play" :size="14" /></button>
      <button class="task-icon-button" type="button" :aria-label="task.type==='weekly_report'?'授权详情':'编辑'" @click="edit(task)"><AppIcon :name="task.type==='weekly_report'?'file':'pencil'" :size="14" /></button>
      <button class="task-icon-button" type="button" aria-label="更多" :aria-expanded="menuId === task.id" @click="openMenu(task.id, $event)"><AppIcon name="ellipsis" :size="15" /></button></div></td></tr></tbody></table></div>
      <footer class="task-pagination">
      <span>共 {{ total }} 条任务 · 每页 {{ query.pageSize }} 条</span>
      <div class="task-page-buttons">
      <button type="button" :disabled="query.page === 1" @click="query.page = (query.page || 1) - 1; refresh()">‹</button>
      <span>{{ query.page }} / {{ totalPages }}</span>
      <button type="button" :disabled="query.page === totalPages" @click="query.page = (query.page || 1) + 1; refresh()">›</button></div></footer></template>
    <div v-else-if="tasks.length" class="task-card-list">
      <article v-for="task in tasks" :key="task.id" class="task-card">
      <div class="task-card-head"><h3>{{ task.name }}</h3>
      <button class="task-icon-button" type="button" :aria-label="task.type==='weekly_report'?'授权详情':'编辑'" @click="edit(task)"><AppIcon :name="task.type==='weekly_report'?'file':'pencil'" :size="14" /></button></div><p>{{ task.description || '暂无描述' }}</p>
      <div class="task-card-meta">
      <span>{{ taskTypeLabels[task.type] }}</span>
      <span>{{state(task)}}</span></div></article></div></template>
    <TaskCalendar v-else-if="tab === 'calendar'" :tasks="tasks" @select="edit" />
    <template v-else>
      <div class="task-record-toolbar"><input v-model="executionSearch" type="search" placeholder="搜索任务名称" /><select v-model="executionStatus"><option value="">全部状态</option><option v-for="(label,key) in executionLabels" :key="key" :value="key">{{ label }}</option></select></div>
      <div v-if="!filteredExecutions.length" class="task-empty"><AppIcon name="file" :size="28" /><strong>暂无执行记录</strong><p>任务运行后，历史结果会显示在这里。</p></div>
      <div v-else class="task-table-wrap"><table class="execution-table">
      <thead>
      <tr><th>任务名称</th><th>执行时间</th><th>耗时</th><th>状态</th><th>使用模型</th><th>触发方式</th></tr></thead>
      <tbody>
      <tr v-for="execution in filteredExecutions" :key="execution.id" @click="selectedExecution = execution">
      <td><strong>{{ execution.taskName }}</strong></td>
      <td :title="timeZoneLabel(execution.timezone)">{{ formatBusinessTime(execution.startedAt, 'short', execution.timezone) }}</td>
      <td>{{ execution.duration ? `${(execution.duration / 1000).toFixed(1)} 秒` : '—' }}</td>
      <td>
      <span class="task-status" :class="`status-${execution.status}`">{{ executionLabels[execution.status] }}</span></td>
      <td>{{ execution.modelName || '—' }}</td>
      <td>{{ triggerLabels[execution.triggerType] }}</td></tr></tbody></table></div></template>
  </section>
  <TaskFormDrawer v-if="showForm" :busy="busy" :request-error="error" :task="editing" :template="template" @close="showForm = false" @save="save" /><TaskTemplateDialog v-if="showTemplates" :templates="taskTemplates" @close="showTemplates = false" @use="create" /><ExecutionDetailDrawer v-if="selectedExecution" :execution="selectedExecution" @close="selectedExecution = undefined" @rerun="executionRerun" />
  <Teleport to="body">
    <div v-if="activeTask" ref="actionMenu" class="task-action-menu" :style="menuStyle" role="group" aria-label="任务操作">
      <button type="button" @click="edit(activeTask)">{{ activeTask.type==='weekly_report'?'授权详情':'查看详情 / 编辑' }}</button>
      <button v-if="activeTask.type!=='weekly_report'" type="button" :disabled="busy" @click="run(activeTask.id)">立即执行</button>
      <button v-if="activeTask.type!=='weekly_report'" type="button" :disabled="busy" @click="duplicate(activeTask)">复制任务</button>
      <button v-if="canToggle(activeTask)" type="button" :disabled="busy" @click="toggle(activeTask)">{{ activeTask.enabled ? '暂停任务' : '恢复任务' }}</button>
      <button class="danger-text" type="button" :disabled="busy" @click="remove(activeTask)">删除任务</button>
    </div>
    <div v-if="report" v-overlay="() => { report = undefined; }" class="task-overlay">
      <section class="task-drawer" role="dialog" aria-modal="true" aria-label="学习周报授权">
        <header class="task-drawer-head"><h2>学习周报授权</h2><button class="task-icon-button" aria-label="关闭" @click="report=undefined"><AppIcon name="close" /></button></header>
        <div class="task-drawer-body">
          <p>{{ report.description }}</p>
          <dl class="execution-meta">
            <div><dt>状态</dt><dd>{{state(report)}}</dd></div>
            <div><dt>执行规则</dt><dd>每周日 {{report.runTime}}</dd></div>
            <div><dt>时区</dt><dd>{{timeZoneLabel(report.timezone)}}</dd></div>
            <div><dt>下次执行</dt><dd>{{formatBusinessTime(report.nextRunAt, 'full', report.timezone)}}</dd></div>
            <div><dt>执行次数 / 上限</dt><dd>{{report.runCount}} / {{report.maxRuns}}</dd></div>
            <div><dt>授权截止日</dt><dd>{{report.endAt}}</dd></div>
          </dl>
          <p>暂停不会延长授权期限。删除后停止后续执行，已保存的笔记和已发送的邮件不会撤回。修改规则需要重新授权。</p>
          <p v-if="error" class="task-error" role="alert">{{error}}</p>
        </div>
        <footer class="task-drawer-foot">
          <button class="task-button danger-text" :disabled="busy || report.scheduleStatus==='RUNNING'" @click="remove(report)">撤销授权并删除</button>
          <button v-if="canToggle(report)" class="task-button task-button-primary" :disabled="busy" @click="toggle(report)">{{report.enabled?'暂停':'恢复'}}</button>
        </footer>
      </section>
    </div>
  </Teleport>
</div>
</template>

