<script setup lang="ts">
import AppIcon from '@/shared/components/AppIcon.vue';
withDefaults(defineProps<{ title: string; description: string; error?: boolean }>(), { error: false });
</script>
<template>
  <div class="nf-empty" :role="error ? 'alert' : 'status'">
    <span class="nf-empty-icon"><AppIcon :name="error ? 'cloud' : 'bell'" :size="28" /></span>
    <h3>{{ title }}</h3><p>{{ description }}</p><slot />
  </div>
</template>
