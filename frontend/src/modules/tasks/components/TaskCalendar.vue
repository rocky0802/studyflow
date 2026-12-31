<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import { BUSINESS_TIME_ZONE, formatBusinessTime, timeZoneLabel } from '@/shared/utils/businessTime';
import { getLearningSettings } from '@/modules/settings/api/settings.api';
import { tasksApi } from '../api/tasks';
import type { CalendarEntry, ScheduledTask } from '../types/tasks';
const props = defineProps<{ tasks: ScheduledTask[] }>();
const emit = defineEmits<{ select: [task: ScheduledTask] }>();
let zone = BUSINESS_TIME_ZONE;
const currentDate = () => formatBusinessTime(Date.now(), 'date', zone);
const todayKey = ref(currentDate());
const monthStart = () => new Date(`${todayKey.value.slice(0, 7)}-01T00:00:00Z`);
// UTC getters retain the civil date used for grid arithmetic, not event instants.
const cursor = ref(monthStart());
const initial = cursor.value;
const zoneWarning = ref(false);
void getLearningSettings().then(prefs => {
  if (!prefs.timezone || !/^\d{4}-/.test(formatBusinessTime(Date.now(), 'date', prefs.timezone))) throw new Error();
  zone = prefs.timezone;
  todayKey.value = currentDate();
  if (cursor.value === initial && initial.getTime() !== monthStart().getTime()) cursor.value = monthStart();
}).catch(() => { zoneWarning.value = true; });
const remoteEntries = ref<CalendarEntry[]>([]);
const error=ref('');
let version=0;
watch([cursor,()=>props.tasks], () => { void loadCalendar(); }, { immediate: true });
async function loadCalendar() {
  const seq=++version;error.value='';remoteEntries.value=[];
  // The server groups each event by its own civil date, including older tasks in other zones.
  const next = Date.UTC(cursor.value.getUTCFullYear(), cursor.value.getUTCMonth()+1, 1);
  const from = new Date(cursor.value.getTime() - 14 * 3600000).toISOString();
  const to = new Date(next + 12 * 3600000 - 1).toISOString();
  try {const entries=await tasksApi.calendar(from,to);if(version===seq)remoteEntries.value=entries;}
  catch(e){if(version===seq)error.value=(e as Error).message;}
}
const monthTitle = computed(() => `${cursor.value.getUTCFullYear()}年${cursor.value.getUTCMonth()+1}月`);
const cells = computed(() => {
  const year=cursor.value.getUTCFullYear(),month=cursor.value.getUTCMonth();
  const offset=(cursor.value.getUTCDay()+6)%7,days=new Date(Date.UTC(year,month+1,0)).getUTCDate();
  return Array.from({length:Math.ceil((offset+days)/7)*7},(_,index)=>{
    const day=index-offset+1;
    const key=day>0&&day<=days?`${year}-${String(month+1).padStart(2,'0')}-${String(day).padStart(2,'0')}`:'';
    return {day,key,items:remoteEntries.value.find(entry=>entry.date===key)?.tasks || []};
  });
});
function move(delta: number) { todayKey.value = currentDate(); cursor.value = new Date(Date.UTC(cursor.value.getUTCFullYear(), cursor.value.getUTCMonth() + delta, 1)); }
function today() { todayKey.value = currentDate(); cursor.value = monthStart(); }
</script>
<template><section class="task-calendar">
      <header class="task-calendar-head">
      <div>
      <button class="task-icon-button" type="button" aria-label="上个月" @click="move(-1)"><AppIcon name="chevron" :size="16" /></button>
      <button class="task-icon-button rotate-chevron" type="button" aria-label="下个月" @click="move(1)"><AppIcon name="chevron" :size="16" /></button><h2>{{ monthTitle }}</h2></div>
      <button class="task-button task-button-quiet" type="button" @click="today">返回今天</button></header>
      <p v-if="error" role="alert">{{error}}</p>
      <p v-if="zoneWarning" role="status">无法读取账号时区，今天按北京时间标记。</p>
      <div class="calendar-weekdays">
      <span v-for="day in ['一', '二', '三', '四', '五', '六', '日']" :key="day">周{{ day }}</span></div>
      <div class="calendar-grid">
      <div v-for="(cell,index) in cells" :key="cell.key || `empty-${index}`" class="calendar-cell" :class="{ empty: !cell.key, today: cell.key === todayKey }"><time v-if="cell.key" :datetime="cell.key">{{ cell.day }}</time>
      <button v-for="task in cell.items.slice(0, 3)" :key="task.id+task.occurrenceAt" class="calendar-task" type="button" :title="`${formatBusinessTime(task.occurrenceAt, 'full', task.timezone)} · ${timeZoneLabel(task.timezone)}`" @click="emit('select', task)"><i :class="`task-dot type-${task.type}`"></i>{{ task.name }}</button>
      <span v-if="cell.items.length > 3" class="calendar-more">+{{ cell.items.length - 3 }} 个任务</span></div></div></section></template>
