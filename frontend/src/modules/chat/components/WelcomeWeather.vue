<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import { useSettingsStore } from '@/modules/settings/stores/settings.store';
import { useLocalClock } from '../composables/useLocalClock';
import { getCurrentWeather, type CurrentWeather } from '../services/weather.service';
const { settings } = useSettingsStore();
const now = useLocalClock();
const weather = ref<CurrentWeather>();
let requestId = 0;
let timer: number | undefined;
const date = computed(() => new Intl.DateTimeFormat('zh-CN', { month: 'long', day: 'numeric' }).format(now.value));
const weekday = computed(() => new Intl.DateTimeFormat('zh-CN', { weekday: 'long' }).format(now.value));
const icon = computed(() => {
  if (!weather.value) return 'sun';
  const { condition, isDay } = weather.value;
  return condition === 'clear' ? (isDay ? 'sun' : 'moon') : condition === 'partly-cloudy' ? (isDay ? 'cloud-sun' : 'cloud-moon') : condition === 'cloudy' ? 'cloud' : condition;
});
async function refresh() {
  const id = ++requestId;
  weather.value = undefined;
  if (!settings.weather.enabled || !settings.weather.city.trim()) return;
  try { const value = await getCurrentWeather(settings.weather); if (id === requestId) weather.value = value; } catch { /* Date and greeting remain available offline. */ }
}
watch(() => [settings.weather.enabled, settings.weather.city, settings.weather.unit], refresh, { immediate: true });
onMounted(() => { timer = window.setInterval(() => { if (!document.hidden) void refresh(); }, 20 * 60 * 1000); });
onUnmounted(() => { requestId++; window.clearInterval(timer); });
</script>
<template>
  <div class="welcome-weather">
    <template v-if="settings.weather.enabled && weather"><span class="weather-details"><AppIcon :name="icon" :size="18" /><span>{{ weather.city }}</span><span>{{ Math.round(weather.temperature) }}°{{ settings.weather.unit === 'fahrenheit' ? 'F' : 'C' }}</span><span>{{ weather.description }}</span><span v-if="weather.demo" class="weather-demo">演示数据</span></span><span class="weather-divider" aria-hidden="true"></span></template>
    <time :datetime="now.toLocaleDateString('en-CA')">{{ date }}<span>{{ weekday }}</span></time>
    <RouterLink to="/settings?section=general" class="weather-configure" title="天气与城市设置" aria-label="天气与城市设置"><AppIcon name="map-pin" :size="14" /></RouterLink>
  </div>
</template>
<style scoped>
.welcome-weather{display:flex;max-width:100%;align-items:center;justify-content:center;flex-wrap:wrap;gap:10px;margin-bottom:20px;color:var(--text-soft);font-size:var(--font-size-base);line-height:1.7}.weather-details{display:inline-flex;align-items:center;flex-wrap:wrap;justify-content:center;gap:8px}.weather-details>.app-icon{color:var(--text-brand)}time{display:inline-flex;gap:10px}.weather-divider{height:12px;border-left:1px solid var(--line)}.weather-demo{color:var(--text-brand);font-size:var(--font-size-xs);}.weather-configure{display:inline-flex;align-items:center;justify-content:center;width:24px;height:24px;border-radius:6px;color:var(--text-soft)}.weather-configure:hover{color:var(--text-brand);background:var(--accent-soft)}.weather-configure:focus-visible{outline:2px solid var(--accent)}
</style>
