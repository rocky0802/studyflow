<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue';
import { canSubmitAmapKey, locationApi, type AmapKeyStatus } from '@/modules/location/api/location.api';
import { storageKeys } from '@/shared/constants/storageKeys';
import SettingsItem from './SettingsItem.vue';

defineProps<{ disabled: boolean }>();
const emit = defineEmits<{ saving: [value: boolean]; changed: [] }>();
const secure = canSubmitAmapKey();
const config = ref<AmapKeyStatus>();
const draft = ref('');
const action = ref<'read' | 'save' | 'remove' | null>(null);
const message = ref('');
const failed = ref(false);
let generation = 0;
let owner: string | null = null;
const description = computed(() => {
  if (!secure) return '请使用 HTTPS 或本机 localhost 配置密钥。';
  if (config.value?.personalConfigured) return '已保存个人 Key，仅当前账户使用。留空不修改。';
  if (config.value?.systemConfigured) return '当前使用系统地图服务。填写后优先使用个人 Key。';
  return '仅自动定位需要，按账户加密保存。手动填写城市无需 Key。';
});

async function update(mode: 'read' | 'save' | 'remove') {
  if (action.value || !secure) return;
  if (mode === 'remove' && !window.confirm('移除个人高德 Key？已保存的城市不会改变。')) return;
  if (owner !== localStorage.getItem(storageKeys.accessToken)) return reset();
  const current = generation;
  action.value = mode;
  message.value = '';
  failed.value = false;
  if (mode !== 'read') emit('saving', true);
  try {
    const result = await (mode === 'save' ? locationApi.saveAmapKey(draft.value)
      : mode === 'remove' ? locationApi.removeAmapKey() : locationApi.amapKeyStatus());
    if (current !== generation) return;
    config.value = result;
    if (mode !== 'read') {
      draft.value = '';
      message.value = mode === 'save' ? '已加密保存，点击“使用定位”或“重新定位”验证。' : '已移除个人 Key。';
      emit('changed');
    }
  } catch (error) {
    if (current !== generation) return;
    failed.value = true;
    message.value = error instanceof Error ? error.message : '无法更新高德 Key，请稍后重试';
  } finally {
    if (current === generation) {
      action.value = null;
      emit('saving', false);
    }
  }
}

function reset() {
  generation++;
  owner = localStorage.getItem(storageKeys.accessToken);
  config.value = undefined;
  action.value = null;
  draft.value = message.value = '';
  emit('saving', false);
  if (owner) void update('read');
}
function onStorage(event: StorageEvent) {
  if (event.key === storageKeys.accessToken || event.key === null) reset();
}
onMounted(() => {
  window.addEventListener('storage', onStorage);
  reset();
});
onUnmounted(() => {
  generation++;
  draft.value = '';
  window.removeEventListener('storage', onStorage);
});
</script>

<template>
  <SettingsItem class="amap-key-item" title="高德 Web 服务 Key" :description="description">
    <form class="amap-key-form" autocomplete="off" @submit.prevent="!disabled && draft.trim() && update('save')">
      <div class="amap-key-row">
        <input v-model="draft" type="password" aria-label="高德 Web 服务 Key" autocomplete="new-password"
          :placeholder="config?.personalConfigured ? '输入新 Key 以替换' : '粘贴高德 Web 服务 Key'"
          maxlength="128" :disabled="!secure || !!action || disabled" spellcheck="false" />
        <button type="submit" :disabled="!secure || !!action || disabled || !draft.trim()">
          {{ action === 'save' ? '保存中...' : config?.personalConfigured ? '替换 Key' : '保存 Key' }}
        </button>
      </div>
      <div class="amap-key-help">
        <a href="https://console.amap.com/" target="_blank" rel="noopener noreferrer">申请高德 Key</a>
        <button v-if="config?.personalConfigured" type="button" :disabled="!!action || disabled" @click="update('remove')">移除个人 Key</button>
      </div>
      <p v-if="message" :role="failed ? 'alert' : 'status'">{{ message }}</p>
    </form>
  </SettingsItem>
</template>

<style scoped>
.amap-key-item :deep(.settings-item-control) { min-width: 0; flex: 1 1 auto; max-width: 440px; }
.amap-key-form { width: 100%; min-width: 0; font-size: var(--font-size-sm); }
.amap-key-row, .amap-key-help { display: flex; align-items: center; gap: 8px; }
.amap-key-row input, .amap-key-row button {
  height: 36px; border: 1px solid var(--line); border-radius: 7px; padding: 0 11px;
  color: var(--text); background: var(--surface); font: inherit;
}
.amap-key-row input { min-width: 0; flex: 1; font-size: var(--font-size-base); }
.amap-key-row button { min-width: 96px; }
.amap-key-form button { cursor: pointer; }
.amap-key-form :disabled { opacity: .6; cursor: not-allowed; }
.amap-key-form :focus-visible { outline: 2px solid var(--accent); outline-offset: 2px; }
.amap-key-row button:hover:enabled { background: var(--accent-soft); border-color: var(--accent); }
.amap-key-help { justify-content: space-between; flex-wrap: wrap; margin-top: 7px; }
.amap-key-help a { color: var(--text-brand); }
.amap-key-help button { background: none; border: none; padding: 0; font: inherit; color: var(--text-soft); }
.amap-key-form p { margin: 6px 0 0; color: var(--text-soft); }
.amap-key-form [role='alert'] { color: #b53649; }
:global(:root[data-theme='dark']) .amap-key-form [role='alert'] { color: #f0a0ae; }
@media (max-width:560px) { .amap-key-row button { min-width: 104px; } }
</style>
