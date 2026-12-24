<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import { tasksApi } from '../api/tasks';
import type { CalendarEntry, ScheduledTask } from '../types/tasks';
const props = defineProps<{ tasks: ScheduledTask[] }>();
const emit = defineEmits<{ select: [task: ScheduledTask] }>();
const cursor = ref(new Date());
const remoteEntries = ref<CalendarEntry[]>([]);
watch(cursor, () => { void loadCalendar(); }, { immediate: true });
async function loadCalendar() {
  const from = new Date(cursor.value.getFullYear(), cursor.value.getMonth(), 1).toISOString();
  const to = new Date(cursor.value.getFullYear(), cursor.value.getMonth() + 1, 0, 23, 59, 59).toISOString();
  try { remoteEntries.value = await tasksApi.calendar(from, to); } catch { remoteEntries.value = []; }
}
const monthTitle = computed(() => new Intl.DateTimeFormat('zh-CN', { year: 'numeric', month: 'long' }).format(cursor.value));
const cells = computed(() => { const year = cursor.value.getFullYear(); const month = cursor.value.getMonth(); const first = new Date(year, month, 1); const offset = (first.getDay() + 6) % 7; const days = new Date(year, month + 1, 0).getDate(); return Array.from({ length: Math.ceil((offset + days) / 7) * 7 }, (_, index) => { const day = index - offset + 1; const date = day > 0 && day <= days ? new Date(year, month, day) : undefined; const key = date ? `${year}-${String(month + 1).padStart(2, '0')}-${String(day).padStart(2, '0')}` : ''; const items = date ? (remoteEntries.value.find(entry => entry.date === key)?.tasks || props.tasks.filter(task => task.enabled && task.nextRunAt?.slice(0, 10) === key)) : []; return { date, key, items }; }); });
function move(delta: number) { cursor.value = new Date(cursor.value.getFullYear(), cursor.value.getMonth() + delta, 1); }
function today() { cursor.value = new Date(); }
</script>
<template><section class="task-calendar"><header class="task-calendar-head"><div><button class="task-icon-button" type="button" aria-label="上个月" @click="move(-1)"><AppIcon name="chevron" :size="16" /></button><button class="task-icon-button rotate-chevron" type="button" aria-label="下个月" @click="move(1)"><AppIcon name="chevron" :size="16" /></button><h2>{{ monthTitle }}</h2></div><button class="task-button task-button-quiet" type="button" @click="today">返回今天</button></header><div class="calendar-weekdays"><span v-for="day in ['一', '二', '三', '四', '五', '六', '日']" :key="day">周{{ day }}</span></div><div class="calendar-grid"><div v-for="(cell,index) in cells" :key="cell.key || `empty-${index}`" class="calendar-cell" :class="{ empty: !cell.date, today: cell.date?.toDateString() === new Date().toDateString() }"><time v-if="cell.date">{{ cell.date.getDate() }}</time><button v-for="task in cell.items.slice(0, 3)" :key="task.id" class="calendar-task" type="button" @click="emit('select', task)"><i :class="`task-dot type-${task.type}`"></i>{{ task.name }}</button><span v-if="cell.items.length > 3" class="calendar-more">+{{ cell.items.length - 3 }} 个任务</span></div></div></section></template>
