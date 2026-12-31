<script setup lang="ts">
import { BUSINESS_TIME_ZONE, businessDate, formatBusinessTime } from '@/shared/utils/businessTime';
import { computed, onMounted, onUnmounted } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import { useSettingsStore } from '@/modules/settings/stores/settings.store';
import { useLocalClock } from '../composables/useLocalClock';
import { useWeatherStore } from '../stores/weather.store';
const { settings } = useSettingsStore();
const weatherStore = useWeatherStore();
const now = useLocalClock();
const weather = computed(() => weatherStore.state.weather);
let timer: number | undefined;
const date = computed(() => new Intl.DateTimeFormat('zh-CN', { timeZone: BUSINESS_TIME_ZONE, month: 'long', day: 'numeric' }).format(now.value));
const weekday = computed(() => new Intl.DateTimeFormat('zh-CN', { timeZone: BUSINESS_TIME_ZONE, weekday: 'long' }).format(now.value));
const icon = computed(() => {
  if (!weather.value) return 'sun';
  const { condition, isDay } = weather.value;
  return condition === 'clear' ? (isDay ? 'sun' : 'moon') : condition === 'partly-cloudy' ? (isDay ? 'cloud-sun' : 'cloud-moon') : condition === 'cloudy' ? 'cloud' : condition;
});
async function refresh() {
  await weatherStore.refresh();
}
const updatedTime = computed(() => {
  if (!weather.value?.updatedAt) return '';
  const value = formatBusinessTime(weather.value.updatedAt, 'time');
  return /^\d{2}:\d{2}$/.test(value) ? value : '';
});
function refreshVisible() { if (!document.hidden) void refresh(); }
onMounted(() => {
  refreshVisible();
  document.addEventListener('visibilitychange', refreshVisible);
  timer = window.setInterval(refreshVisible, 20 * 60 * 1000);
});
onUnmounted(() => {
  document.removeEventListener('visibilitychange', refreshVisible);
  window.clearInterval(timer);
});
</script>
<template>
  <div class="welcome-weather">
    <template v-if="settings.weather.enabled && weather"><span class="weather-details"><AppIcon :name="icon" :size="18" /><span class="weather-city">{{ weather.city }}</span><span class="weather-temperature">{{ Math.round(weather.temperature) }}°{{ settings.weather.unit === 'fahrenheit' ? 'F' : 'C' }}</span><span>{{ weather.description }}</span><span class="weather-range">最高 {{ Math.round(weather.temperatureMax) }}° / 最低 {{ Math.round(weather.temperatureMin) }}°</span><span v-if="updatedTime" class="weather-updated">更新于 {{ updatedTime }}</span></span><span class="weather-divider" aria-hidden="true"></span></template>
    <span v-else-if="weatherStore.unavailable" class="weather-unavailable"><AppIcon name="cloud" :size="16" />{{ settings.weather.city }} · 天气暂不可用</span>
    <time :datetime="businessDate(now)">{{ date }}<span>{{ weekday }}</span></time>
    <RouterLink to="/settings?section=general" class="weather-configure" title="天气与城市设置" aria-label="天气与城市设置"><AppIcon name="map-pin" :size="14" /></RouterLink>
  </div>
</template>
<style scoped>
.welcome-weather{display:flex;max-width:100%;align-items:center;justify-content:center;flex-wrap:wrap;gap:10px;margin-bottom:20px;color:var(--text-soft);font-size:var(--font-size-base);line-height:1.7}.weather-details{display:inline-flex;align-items:center;flex-wrap:wrap;justify-content:center;gap:8px}.weather-details>.app-icon{color:var(--text-brand)}.weather-city{color:var(--text);font-weight:var(--font-weight-medium)}.weather-temperature{color:var(--text);font-size:var(--font-size-md);font-weight:var(--font-weight-semibold)}.weather-range,.weather-updated{color:var(--text-faint);font-size:var(--font-size-xs)}.weather-unavailable{display:inline-flex;align-items:center;gap:5px;color:var(--text-faint);font-size:var(--font-size-sm)}time{display:inline-flex;gap:10px}.weather-divider{height:12px;border-left:1px solid var(--line)}.weather-configure{display:inline-flex;align-items:center;justify-content:center;width:24px;height:24px;border-radius:6px;color:var(--text-soft)}.weather-configure:hover{color:var(--text-brand);background:var(--accent-soft)}.weather-configure:focus-visible{outline:2px solid var(--accent)}
</style>
