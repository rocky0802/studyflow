<script setup lang="ts">
defineProps<{ text: string; tone?: string }>();
</script>
<template><span class="provider-icon" :class="tone">{{ text.slice(0, 1).toUpperCase() }}</span></template>
