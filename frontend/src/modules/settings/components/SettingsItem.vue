<script setup lang="ts">
defineProps<{ title: string; description?: string }>();
</script>

<template>
  <div class="settings-item"><div class="settings-item-copy"><strong>{{ title }}</strong><p v-if="description">{{ description }}</p></div><div class="settings-item-control"><slot /></div></div>
</template>
