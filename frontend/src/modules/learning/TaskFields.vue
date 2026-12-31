<script setup lang="ts">
import ResourcePicker from './ResourcePicker.vue';
import type { ResourceOption, TaskInput } from './api';
const model = defineModel<TaskInput>({ required: true });
defineProps<{ timezone: string; resources?: ResourceOption[]; minDate?: string; maxDate?: string }>();
</script>

<template>
  <label>任务名称 <input v-model.trim="model.title" required maxlength="200" /></label>
  <label>描述 <textarea v-model="model.description" maxlength="1000" rows="3" /></label>
  <label>学习目标 <input v-model="model.objective" maxlength="1000" /></label>
  <label>课程 / 学习主题 <input v-model="model.courseName" maxlength="120" /></label>
  <div class="learn-fields">
    <label>计划日期 <input v-model="model.date" type="date" required :min="minDate" :max="maxDate" /></label>
    <label>截止时间 <input v-model="model.deadline" type="datetime-local" /></label>
    <label>预计分钟数 <input v-model.number="model.estimatedMinutes" type="number" min="1" max="600" required /></label>
    <label>优先级 <select v-model="model.priority"><option value="LOW">低</option><option value="NORMAL">普通</option><option value="HIGH">高</option></select></label>
  </div>
  <label class="learn-check"><input type="checkbox" :checked="model.remindAt !== null" @change="model.remindAt = model.remindAt === null ? `${model.date}T08:00` : null" /> 设置学习提醒</label>
  <label v-if="model.remindAt !== null">提醒时间 <input v-model="model.remindAt" type="datetime-local" required /></label>
  <small>日期和时间按 {{ timezone }} 计算。</small>
  <ResourcePicker v-model="model.resources" :initial="resources" />
</template>
