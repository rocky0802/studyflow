<script setup lang="ts">
defineProps<{ title: string; description?: string }>();
</script>

<template>
  <section class="settings-section"><header class="settings-section-heading"><h3>{{ title }}</h3><p v-if="description">{{ description }}</p></header><div class="settings-section-body"><slot /></div></section>
</template>
