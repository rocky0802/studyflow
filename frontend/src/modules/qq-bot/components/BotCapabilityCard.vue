<script setup lang="ts">
import AppIcon from '@/shared/components/AppIcon.vue';
import type { BotCapabilityKey } from '../types/qq-bot.types';
defineProps<{ icon: 'message' | 'database' | 'file' | 'brain' | 'list' | 'clock' | 'scan' | 'note'; title: string; description: string; example: string; modelValue: boolean; pending?: boolean }>();
const emit = defineEmits<{ 'update:modelValue': [value: boolean] }>();
</script>
<template><article class="capability-card"><div class="capability-icon"><AppIcon :name="icon" :size="19" /></div><div class="capability-copy"><div class="capability-title"><h3>{{ title }}</h3><span v-if="pending" class="pending-badge">待接入</span><button v-else type="button" class="switch" role="switch" :aria-checked="modelValue" :class="{ on: modelValue }" @click="emit('update:modelValue', !modelValue)"><i></i></button></div><p>{{ description }}</p><small>{{ example }}</small></div></article></template>
