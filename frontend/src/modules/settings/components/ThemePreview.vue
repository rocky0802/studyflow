<script setup lang="ts">
import type { ThemeMode } from '../types/settings.types';
defineProps<{ mode: ThemeMode; active: boolean }>();
const emit = defineEmits<{ select: [mode: ThemeMode] }>();
</script>

<template>
  <button class="theme-preview" :class="[`theme-${mode}`, { active }]" type="button" @click="emit('select', mode)">
    <span class="preview-window"><i></i><b></b><em></em></span><strong>{{ mode === 'light' ? '浅色' : mode === 'dark' ? '深色' : '跟随系统' }}</strong><small v-if="active">当前使用</small>
  </button>
</template>
