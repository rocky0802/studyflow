import { computed, reactive, watch } from 'vue';
import { defineStore } from 'pinia';
import { useSettingsStore } from '@/modules/settings/stores/settings.store';
import { getCurrentWeather, weatherKey, type CurrentWeather } from '../services/weather.service';

export const useWeatherStore = defineStore('studyflow-weather', () => {
  const settingsStore = useSettingsStore();
  const { settings } = settingsStore;
  const state = reactive<{
    weather: CurrentWeather | null;
    loading: boolean;
    error: string;
  }>({ weather: null, loading: false, error: '' });
  let requestId = 0;
  let pending: Promise<void> | null = null;
  let lastKey = '';

  const unavailable = computed(() => Boolean(settings.weather.enabled && settings.weather.city.trim() && state.error));
  const selection = computed(() => settings.weather.enabled ? weatherKey(settings.weather) : '');

  async function refresh(): Promise<void> {
    const key = selection.value;
    if (key === lastKey && pending) return pending;
    if (key !== lastKey) state.weather = null;
    lastKey = key;
    const current = ++requestId;
    state.error = '';
    if (!settings.weather.enabled || !settings.weather.city.trim()) {
      state.weather = null;
      state.loading = false;
      pending = null;
      return;
    }
    state.loading = true;
    pending = (async () => {
      try {
        const value = await getCurrentWeather(settings.weather);
        if (current === requestId) state.weather = value;
      } catch {
        if (current === requestId) {
          state.weather = null;
          state.error = '天气暂不可用';
        }
      } finally {
        if (current === requestId) state.loading = false;
      }
    })();
    try {
      await pending;
    } finally {
      if (current === requestId) pending = null;
    }
  }

  watch(selection, () => { void refresh(); }, { immediate: true });

  return { state, unavailable, refresh };
});
