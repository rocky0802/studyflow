<script setup lang="ts">
import { onUnmounted, ref } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import SettingsItem from './SettingsItem.vue';
import SettingsSection from './SettingsSection.vue';
import { useSettingsStore } from '../stores/settings.store';
import { getCurrentWeather, requestWeatherLocation } from '@/modules/chat/services/weather.service';
const { settings } = useSettingsStore();
const locating = ref(false);
const status = ref('');
let active = true;
onUnmounted(() => { active = false; });
async function locate() {
  locating.value = true;
  status.value = '';
  try {
    const coords = await requestWeatherLocation();
    if (!active) return;
    const weather = await getCurrentWeather({ city: '', unit: settings.weather.unit, latitude: coords.latitude, longitude: coords.longitude });
    if (!active) return;
    settings.weather.city = weather.city;
    status.value = weather.demo ? '定位接口返回演示数据，请手动确认城市。' : `已选择 ${weather.city}`;
  } catch (error) { if (active) status.value = error instanceof Error ? error.message : '天气接口暂未接入，请手动输入城市'; }
  finally { if (active) locating.value = false; }
}
</script>
<template>
  <SettingsSection title="欢迎页天气" description="偏好自动保存在本机。天气接口未接入或获取失败时，欢迎页仅显示日期。">
    <SettingsItem title="显示当地天气" description="只在空白对话显示，不会自动请求定位。"><button class="switch" type="button" role="switch" aria-label="显示当地天气" :aria-checked="settings.weather.enabled" @click="settings.weather.enabled = !settings.weather.enabled"><i></i></button></SettingsItem>
    <SettingsItem title="城市" description="输入城市名，或主动授权一次定位；不保存精确坐标。"><div class="weather-city-control"><input v-model.lazy.trim="settings.weather.city" type="text" placeholder="例如：杭州" aria-label="天气城市" maxlength="60" /><button type="button" class="weather-location-button" :disabled="locating || !settings.weather.enabled" @click="locate"><AppIcon name="map-pin" :size="15" />{{ locating ? '定位中' : '使用定位' }}</button></div></SettingsItem>
    <SettingsItem title="温度单位"><select v-model="settings.weather.unit" aria-label="温度单位"><option value="celsius">摄氏度（°C）</option><option value="fahrenheit">华氏度（°F）</option></select></SettingsItem>
    <p v-if="status" class="weather-preference-status" role="status">{{ status }}</p>
  </SettingsSection>
</template>
<style scoped>
.weather-city-control{display:flex;min-width:0;gap:8px;flex-wrap:wrap;justify-content:flex-end}.weather-city-control input{width:120px;min-width:0;height:34px;padding:0 10px;border:1px solid var(--line);border-radius:7px;color:var(--text);background:var(--surface);font-size:var(--font-size-base)}.weather-location-button{display:flex;align-items:center;gap:5px;padding:6px 9px;border:1px solid var(--line);border-radius:7px;color:var(--text-soft);background:var(--surface);cursor:pointer;font-size:var(--font-size-sm)}.weather-location-button:disabled{opacity:.6;cursor:wait}.weather-preference-status{margin:12px 19px;color:var(--text-soft);font-size:var(--font-size-base);line-height:1.7}@media(max-width:560px){.weather-city-control{justify-content:flex-start}}
</style>
