<script setup lang="ts">
import AppIcon from '@/shared/components/AppIcon.vue';
import type { ProfileTab } from '../types/profile.types';
defineProps<{ modelValue: ProfileTab }>();
const emit = defineEmits<{ 'update:modelValue': [value: ProfileTab] }>();
const tabs = [ { id: 'personal', label: '个人资料', icon: 'user' }, { id: 'security', label: '账号安全', icon: 'lock' }, { id: 'bindings', label: '第三方绑定', icon: 'globe' }, { id: 'learning', label: '学习档案', icon: 'book' }, { id: 'data', label: '数据管理', icon: 'database' } ] as const;
function keyboard(event: KeyboardEvent, index: number) {
  let next = index;
  if (event.key === 'ArrowRight') next = (index + 1) % tabs.length;
  else if (event.key === 'ArrowLeft') next = (index + tabs.length - 1) % tabs.length;
  else if (event.key === 'Home') next = 0; else if (event.key === 'End') next = tabs.length - 1; else return;
  event.preventDefault(); (event.currentTarget as HTMLElement).parentElement?.querySelectorAll<HTMLButtonElement>('[role=tab]')[next]?.focus();
  emit('update:modelValue', tabs[next]!.id);
}
</script>
<template><nav class="pf-tabs" role="tablist" aria-label="账户设置"><button v-for="(tab, index) in tabs" :id="`pf-tab-${tab.id}`" :key="tab.id" type="button" role="tab" :aria-selected="modelValue === tab.id" aria-controls="pf-tab-panel" :tabindex="modelValue === tab.id ? 0 : -1" :class="{ active: modelValue === tab.id }" @click="emit('update:modelValue', tab.id)" @keydown="keyboard($event, index)"><AppIcon :name="tab.icon" :size="17" />{{ tab.label }}</button></nav></template>
