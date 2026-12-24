<script setup lang="ts">
import { computed } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import type { UserStatistics } from '../types/profile.types';
const props = defineProps<{ statistics: UserStatistics | null; loading: boolean }>();
const metrics = computed(() => [
  { name: '累计学习时长', icon: 'clock' as const, tone: 'violet', value: props.statistics?.totalStudyMinutes == null ? null : Math.round(props.statistics.totalStudyMinutes / 60 * 10) / 10, unit: '小时' },
  { name: 'AI 对话次数', icon: 'message' as const, tone: 'blue', value: props.statistics?.totalConversations, unit: '次' },
  { name: '学习笔记', icon: 'note' as const, tone: 'amber', value: props.statistics?.totalNotes, unit: '篇' },
  { name: '已完成学习任务', icon: 'check' as const, tone: 'green', value: props.statistics?.completedTasks, unit: '项' }
]);
</script>
<template><section class="pf-statistics" aria-label="学习数据概览"><article v-for="item in metrics" :key="item.name" class="pf-stat pf-card"><div><span class="pf-stat-label">{{ item.name }}</span><div class="pf-stat-value"><strong>{{ loading ? '…' : item.value == null ? '—' : item.value.toLocaleString() }}</strong><span>{{ item.value == null ? '暂无数据' : item.unit }}</span></div></div><span class="pf-stat-icon" :class="item.tone"><AppIcon :name="item.icon" :size="20" /></span></article></section></template>
