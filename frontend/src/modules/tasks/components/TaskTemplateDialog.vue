<script setup lang="ts">
import AppIcon from '@/shared/components/AppIcon.vue';
import type { TaskTemplate } from '../types/tasks';
defineProps<{ templates: TaskTemplate[] }>();
const emit = defineEmits<{ close: []; use: [template: TaskTemplate] }>();
</script>
<template><Teleport to="body"><div v-overlay="() => emit('close')" class="task-modal-backdrop"><section class="task-template-dialog" role="dialog" aria-modal="true" aria-label="任务模板"><header><div><p>TASK TEMPLATES</p><h2>任务模板</h2><span>选择一个模板，保存前仍可调整所有参数。</span></div><button class="task-icon-button" type="button" aria-label="关闭" @click="emit('close')"><AppIcon name="close" /></button></header><div class="task-template-grid"><article v-for="template in templates" :key="template.id" class="task-template-card"><span class="task-template-icon"><AppIcon :name="template.icon" :size="19" /></span><div><small>{{ template.category }}</small><h3>{{ template.name }}</h3><p>{{ template.description }}</p><button class="task-text-button" type="button" @click="emit('use', template)">使用模板 <AppIcon name="arrow" :size="14" /></button></div></article></div></section></div></Teleport></template>
