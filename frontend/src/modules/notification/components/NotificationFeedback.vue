<script setup lang="ts">
import { computed, ref, watch, onUnmounted } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import { useNotificationStore } from '../stores/notification.store';
const store = useNotificationStore();
const visible = ref(false);
const message = computed(() => store.actionError || store.notice);
let timer: ReturnType<typeof setTimeout> | undefined;
watch(message, value => { clearTimeout(timer); visible.value = Boolean(value); if (value && !store.actionError) timer = setTimeout(() => { visible.value = false; }, 4500); });
onUnmounted(() => clearTimeout(timer));
</script>
<template><Teleport to="body"><div v-if="visible && message" class="nf-toast" :role="store.actionError ? 'alert' : 'status'"><AppIcon :name="store.actionError ? 'info' : 'check'" :size="17" /><span>{{ message }}</span><button type="button" class="icon-button" aria-label="关闭提示" @click="visible = false"><AppIcon name="close" :size="14" /></button></div></Teleport></template>
