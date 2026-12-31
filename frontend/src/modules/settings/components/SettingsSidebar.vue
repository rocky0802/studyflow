<script setup lang="ts">
import AppIcon from '@/shared/components/AppIcon.vue';
type IconName = 'settings' | 'sun' | 'layers' | 'message' | 'globe' | 'book' | 'bell' | 'file' | 'user' | 'lock' | 'info';
defineProps<{ active: string; items: Array<{ id: string; label: string; icon: IconName }> }>();
const emit = defineEmits<{ select: [id: string] }>();
</script>

<template>
  <nav class="settings-sidebar" aria-label="设置分类">
    <p class="settings-nav-title">设置</p>
    <button v-for="item in items" :key="item.id" class="settings-nav-item" :class="{ active: active === item.id }" type="button" @click="emit('select', item.id)">
      <span class="settings-nav-icon"><AppIcon :name="item.icon" :size="16" /></span><span>{{ item.label }}</span>
    </button>
  </nav>
</template>
