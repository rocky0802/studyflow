<script setup lang="ts">
import { computed } from 'vue';
import { RouterLink } from 'vue-router';
import AppIcon from '@/shared/components/AppIcon.vue';
import type { UserStatistics } from '../types/profile.types';
const props = defineProps<{ statistics: UserStatistics | null; loading: boolean; error: boolean }>();
function duration(minutes: number) {
  return [...(minutes >= 60 ? [{ value: Math.floor(minutes / 60), unit: '小时' }] : []), { value: minutes >= 60 ? minutes % 60 : minutes, unit: '分钟' }];
}
const metrics = computed(() => [
  { name: '累计学习时长', icon: 'clock' as const, tone: 'violet', parts: props.statistics ? duration(props.statistics.totalStudyMinutes) : [] },
  { name: '今日学习时长', icon: 'clock' as const, tone: 'violet', parts: props.statistics ? duration(Math.floor(props.statistics.todayStudySeconds / 60)) : [] },
  { name: 'AI 对话次数', icon: 'message' as const, tone: 'blue', value: props.statistics?.totalConversations, unit: '次' },
  { name: '学习笔记', icon: 'note' as const, tone: 'amber', value: props.statistics?.totalNotes, unit: '篇' },
  { name: '已完成学习任务', icon: 'check' as const, tone: 'green', value: props.statistics?.completedTasks, unit: '项', path: '/learning?status=COMPLETED' },
  { name: 'OCR 识别记录', icon: 'scan' as const, tone: 'blue', value: props.statistics?.totalOcrRecords, unit: '条' }
].map(item => ({ ...item, parts: item.parts ?? (item.value == null ? [] : [{ value: item.value, unit: item.unit }]) })));
</script>
<template>
  <section class="pf-statistics" aria-label="学习数据概览" :aria-busy="loading">
    <component :is="item.path ? RouterLink : 'article'" v-for="item in metrics" :key="item.name" :to="item.path" class="pf-stat pf-card" :class="{ 'pf-stat-link': item.path }">
      <div class="pf-stat-head"><span class="pf-stat-label">{{ item.name }}</span><span class="pf-stat-icon" :class="item.tone"><AppIcon :name="item.icon" :size="20" /></span></div>
      <div class="pf-stat-value">
        <strong v-if="loading || error || !item.parts.length">{{ loading ? '…' : error ? '加载失败' : '—' }}</strong>
        <span v-for="part in loading || error ? [] : item.parts" :key="part.unit" class="pf-stat-pair"><strong>{{ part.value.toLocaleString() }}</strong> {{ part.unit }}</span>
      </div>
    </component>
  </section>
</template>
<style scoped>
.pf-statistics{grid-template-columns:repeat(auto-fit,minmax(min(13rem,100%),1fr))}
.pf-stat{display:block;min-width:0}
.pf-stat-head{display:flex;align-items:center;justify-content:space-between;gap:8px}
.pf-stat-value{flex-wrap:wrap}
.pf-stat-pair{display:inline-flex;align-items:baseline;gap:.25em;white-space:nowrap}
.pf-stat-link{color:inherit;text-decoration:none}
.pf-stat-link:hover .pf-stat-label{text-decoration:underline}
</style>
