<script setup lang="ts">
import { computed, onUnmounted, ref, watch } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import SettingsItem from './SettingsItem.vue';
import SettingsSection from './SettingsSection.vue';
import AmapKeySettings from './AmapKeySettings.vue';
import { useSettingsStore } from '../stores/settings.store';
import { useWeatherStore } from '@/modules/chat/stores/weather.store';

const settingsStore = useSettingsStore();
const { settings } = settingsStore;
useWeatherStore();
const locating = computed(() => settingsStore.cityOperation === 'locate');
const busy = computed(() => settingsStore.cityOperation !== null);
const updatingKey = ref(false);
const locateState = ref<'idle' | 'success' | 'retry'>(settings.weather.source === 'GEOLOCATION' ? 'retry' : 'idle');
const cityInput = ref(settings.weather.city);
const status = ref('');
const statusKind = ref<'success' | 'error'>('success');
let active = true;
let locateStateTimer: number | undefined;
onUnmounted(() => {
  active = false;
  window.clearTimeout(locateStateTimer);
});
watch(() => settings.weather.city, (city, previous) => {
  if (!city || cityInput.value === previous || busy.value) cityInput.value = city;
});
watch(() => settings.weather.source, source => {
  if (source !== 'GEOLOCATION') locateState.value = 'idle';
  else if (locateState.value !== 'success') locateState.value = 'retry';
});

function setStatus(message: string, kind: 'success' | 'error') {
  status.value = message;
  statusKind.value = kind;
}

async function locate() {
  if (busy.value || updatingKey.value) return;
  window.clearTimeout(locateStateTimer);
  setStatus('', 'success');
  try {
    const location = await settingsStore.saveCity();
    if (!active) return;
    cityInput.value = location.city;
    locateState.value = 'success';
    locateStateTimer = window.setTimeout(() => {
      if (active && locateState.value === 'success') locateState.value = 'retry';
    }, 1800);
    setStatus(`定位成功，已选择 ${location.city}`, 'success');
  } catch (error) {
    if (active) {
      locateState.value = 'retry';
      cityInput.value = settings.weather.city;
      setStatus(error instanceof Error ? error.message : '无法获取当前位置，请手动输入城市', 'error');
    }
  }
}

async function saveManualCity() {
  const city = cityInput.value.trim();
  if (busy.value || city === settings.weather.city) return;
  if (!city) {
    cityInput.value = settings.weather.city;
    return;
  }
  setStatus('', 'success');
  try {
    const saved = await settingsStore.saveCity(city);
    if (!active) return;
    cityInput.value = saved.city;
    locateState.value = 'idle';
    setStatus(`已保存城市：${saved.city}`, 'success');
  } catch (error) {
    if (active) {
      cityInput.value = settings.weather.city;
      setStatus(error instanceof Error ? error.message : '城市保存失败，请稍后重试', 'error');
    }
  }
}
</script>
<template>
  <SettingsSection title="城市与天气" description="城市设置保存在当前账户，同步到学习工作台和 AI 智能对话首页。">
    <SettingsItem title="显示当地天气" description="仅在你主动点击“使用定位”时申请浏览器定位权限。"><button class="switch" type="button" role="switch" aria-label="显示当地天气" :aria-checked="settings.weather.enabled" @click="settings.weather.enabled = !settings.weather.enabled"><i></i></button></SettingsItem>
    <SettingsItem class="weather-city-item" title="城市" description="输入城市名，或主动授权一次定位；不保存精确坐标。">
      <div class="weather-city-control" :aria-busy="busy">
        <input v-model.trim="cityInput" type="text" placeholder="输入城市，回车保存" aria-label="天气城市"
          maxlength="120" autocomplete="address-level2" :disabled="busy" @change="saveManualCity"
          @keydown.enter="!$event.isComposing && ($event.target as HTMLInputElement).blur()" />
        <button type="button" class="weather-location-button" :class="{ success: !locating && locateState === 'success' }"
          :disabled="busy || updatingKey" @mousedown.prevent @click="locate">
          <AppIcon name="map-pin" :size="15" />{{ locating ? '正在定位...' : locateState === 'success' ? '定位成功' : locateState === 'retry' ? '重新定位' : '使用定位' }}
        </button>
      </div>
    </SettingsItem>
    <AmapKeySettings :disabled="locating" @saving="updatingKey = $event" @changed="status = ''" />
    <SettingsItem title="温度单位"><select v-model="settings.weather.unit" aria-label="温度单位"><option value="celsius">摄氏度（°C）</option><option value="fahrenheit">华氏度（°F）</option></select></SettingsItem>
    <p v-if="status" class="weather-preference-status" :class="statusKind" :role="statusKind === 'error' ? 'alert' : 'status'"><AppIcon :name="statusKind === 'success' ? 'check' : 'info'" :size="15" />{{ status }}</p>
  </SettingsSection>
</template>
<style scoped>
.weather-city-item :deep(.settings-item-control){min-width:0;flex:1 1 auto;max-width:440px}
.weather-location-button:focus-visible{outline:2px solid var(--accent);outline-offset:2px}
.weather-city-control{display:flex;width:min(440px,100%);min-width:0;gap:8px;align-items:center;flex-wrap:wrap;justify-content:flex-end}.weather-city-control input{flex:1 1 210px;width:240px;min-width:0;height:36px;padding:0 11px;border:1px solid var(--line);border-radius:7px;outline:0;color:var(--text);background:var(--surface);font-size:var(--font-size-base);transition:border-color 150ms ease,box-shadow 150ms ease}.weather-city-control input:focus{border-color:var(--accent);box-shadow:0 0 0 3px var(--accent-soft)}.weather-city-control input:disabled{opacity:.68;cursor:wait}.weather-location-button{display:inline-flex;min-width:96px;min-height:36px;align-items:center;justify-content:center;gap:5px;padding:6px 11px;border:1px solid var(--line);border-radius:7px;color:var(--text-soft);background:var(--surface);cursor:pointer;font-size:var(--font-size-sm);white-space:nowrap;transition:border-color 150ms ease,color 150ms ease,background 150ms ease}.weather-location-button:hover:not(:disabled){border-color:var(--accent);color:var(--text-brand);background:var(--accent-soft)}.weather-location-button.success{border-color:#72b99a;color:#3e8b6c;background:#ecf8f2}.weather-location-button:disabled{opacity:.6;cursor:wait}.weather-preference-status{display:flex;align-items:center;gap:6px;margin:12px 19px;color:var(--text-soft);font-size:var(--font-size-sm);line-height:1.7}.weather-preference-status.success{color:#3e8b6c}.weather-preference-status.error{color:#c15568}:global(:root[data-theme='dark']) .weather-location-button.success{border-color:#3d8068;color:#9bd6bd;background:#17372e}:global(:root[data-theme='dark']) .weather-preference-status.success{color:#9bd6bd}:global(:root[data-theme='dark']) .weather-preference-status.error{color:#f0a0ae}@media(max-width:560px){.weather-city-control{width:100%;justify-content:flex-start}.weather-city-control input{flex-basis:180px}.weather-location-button{min-width:104px}.weather-preference-status{margin:10px 14px}}
</style>
