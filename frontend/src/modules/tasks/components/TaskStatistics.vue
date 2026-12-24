<script setup lang="ts">
import AppIcon from '@/shared/components/AppIcon.vue';
import type { TaskStatistics } from '../types/tasks';
const props = defineProps<{ statistics: TaskStatistics; selected: string }>();
const emit = defineEmits<{ select: [key: 'all' | 'enabled' | 'paused' | 'failed'] }>();
const cards = [
  { key: 'all', title: '全部任务', hint: '已创建的计划', icon: 'layers', value: () => props.statistics.all },
  { key: 'enabled', title: '运行中', hint: '等待计划执行', icon: 'play', value: () => props.statistics.enabled },
  { key: 'paused', title: '已暂停', hint: '可随时恢复', icon: 'clock', value: () => props.statistics.paused },
  { key: 'failed', title: '执行失败', hint: '最近一次失败', icon: 'info', value: () => props.statistics.failed }
] as const;
</script>
<template><div class="task-stat-grid"><button v-for="card in cards" :key="card.key" class="task-stat" :class="{ selected: selected === card.key }" type="button" @click="emit('select', card.key)"><span class="task-stat-icon"><AppIcon :name="card.icon" :size="18" /></span><span class="task-stat-copy"><small>{{ card.title }}</small><strong>{{ card.value() }}</strong><em>{{ card.hint }}</em></span></button></div></template>
