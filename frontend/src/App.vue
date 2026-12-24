<script setup lang="ts">
import { computed } from 'vue';
import { RouterView } from 'vue-router';
import { useRoute } from 'vue-router';
import MainLayout from '@/layouts/MainLayout.vue';

const route = useRoute();
const showMainLayout = computed(() => Boolean(route.meta.requiresAuth));
</script>

<template>
  <MainLayout v-if="showMainLayout" />
  <RouterView v-else />
</template>
