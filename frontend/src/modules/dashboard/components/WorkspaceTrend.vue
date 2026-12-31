<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { workspace, type Trend } from '../api/workspace';
import { duration, message } from '../utils/format';

const props = defineProps<{ week: Trend }>();
const month = ref<Trend>();
const trend = computed(() => month.value ?? props.week);
const loading = ref(false);
const error = ref('');
const step = computed(() => Math.max(1, Math.ceil(Math.max(...trend.value.days.map(d => d.studySeconds)) / 240)));
const points = computed(() => trend.value.days.map((day, i, days) => ({
  ...day, x: days.length === 1 ? 260 : 520 * i / (days.length - 1), y: 180 - 180 * day.studySeconds / (240 * step.value)
})));
const path = computed(() => 'M' + points.value.map(p => `${p.x} ${p.y}`).join(' L'));
const labels = computed(() => points.value.filter((_, i) => !month.value || i % 6 === 0 || i === 29));

async function fetchMonth() {
  loading.value = true;
  error.value = '';
  try { month.value = await workspace.trend(30); }
  catch (e) { month.value = undefined; error.value = message(e); }
  finally { loading.value = false; }
}
watch(() => props.week, () => { if (month.value) void fetchMonth(); });
</script>

<template>
  <article class="panel trend-panel">
    <div class="panel-heading"><div><h3>学习趋势</h3><p>最近 {{ points.length }} 天学习时长</p></div>
      <button class="text-button" :disabled="loading" @click="month ? month = undefined : fetchMonth()">{{ loading ? '加载中…' : month ? '查看 7 天' : '查看 30 天' }}</button>
      <span class="trend-total">{{ duration(trend.totalSeconds) }}</span>
    </div>
    <p v-if="error" role="alert">{{ error }} <button class="text-button" @click="fetchMonth">重试</button></p>
    <div class="chart-wrap">
      <div class="chart-labels"><span v-for="n in [4, 3, 2, 1, 0]" :key="n">{{ n * step }}m</span></div>
      <svg class="trend-chart" viewBox="0 0 520 180" preserveAspectRatio="none" role="img" :aria-label="`最近 ${points.length} 天学习时长`">
        <path class="chart-grid" d="M0 0H520M0 45H520M0 90H520M0 135H520M0 180H520" />
        <template v-if="points.length > 1"><path class="chart-area" :d="path + ' V180 H0Z'" /><path class="chart-line" :d="path" /></template>
        <circle v-for="point in points" :key="point.date" :cx="point.x" :cy="point.y" r="5" class="chart-dot">
          <title>{{ point.date }} · {{ duration(point.studySeconds) }} · 完成 {{ point.completedTasks }} 项 · 活动 {{ point.activities }} 次</title>
        </circle>
      </svg>
      <div class="chart-days"><span v-for="point in labels" :key="point.date">{{ point.date.slice(5).replace('-', '/') }}</span></div>
    </div>
  </article>
</template>
