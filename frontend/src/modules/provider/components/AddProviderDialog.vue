<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import ProviderIcon from './ProviderIcon.vue';
import { providerGroupLabels, providerPresets } from '../constants/provider-presets';
defineProps<{ requestError?: string }>();

const emit = defineEmits<{ close: []; select: [id: string]; custom: []; import: [] }>();
const query = ref('');
const filtered = computed(() => providerPresets.filter(preset => [preset.name, ...preset.aliases].join(' ').toLowerCase().includes(query.value.trim().toLowerCase())));
function closeOnEscape(event: KeyboardEvent) { if (event.key === 'Escape') emit('close'); }
onMounted(() => window.addEventListener('keydown', closeOnEscape));
onUnmounted(() => window.removeEventListener('keydown', closeOnEscape));
</script>
<template>
  <div class="provider-modal-backdrop" @click.self="emit('close')">
    <section class="provider-dialog add-provider-dialog" role="dialog" aria-modal="true" aria-labelledby="add-provider-title">
      <header class="dialog-header"><div><p class="dialog-kicker">MODEL SERVICES</p><h2 id="add-provider-title">添加模型供应商</h2></div><button class="dialog-close" type="button" aria-label="关闭" @click="emit('close')"><AppIcon name="plus" :size="18" /></button></header>
      <div class="dialog-search"><AppIcon name="search" :size="16" /><input v-model="query" type="search" placeholder="搜索供应商、别名或关键词" autofocus /></div>
      <p v-if="requestError" class="field-error" role="alert">{{ requestError }}</p>
      <div class="preset-list">
        <template v-for="group in ['international', 'domestic', 'local'] as const" :key="group">
          <p v-if="filtered.some(item => item.group === group)" class="preset-group-title">{{ providerGroupLabels[group] }}</p>
          <button v-for="preset in filtered.filter(item => item.group === group)" :key="preset.id" class="preset-row" type="button" @click="emit('select', preset.id)"><ProviderIcon :text="preset.logo" :tone="group" /><span><strong>{{ preset.name }}</strong><small>{{ preset.description }}</small></span><AppIcon name="arrow" :size="15" /></button>
        </template>
        <div v-if="!filtered.length" class="empty-preset">没有匹配的供应商</div>
      </div>
      <footer class="dialog-footer"><button type="button" @click="emit('custom')"><AppIcon name="plus" :size="15" /> 自定义供应商</button><button type="button" @click="emit('import')"><AppIcon name="upload" :size="15" /> 从剪贴板导入</button></footer>
    </section>
  </div>
</template>
