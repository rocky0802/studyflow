<script setup lang="ts">
import type { PlanInput } from './api';
const model = defineModel<PlanInput>({ required: true });
</script>

<template>
  <label>计划名称 <input v-model.trim="model.title" required maxlength="200" /></label>
  <label>学习目标 <textarea v-model.trim="model.objective" required maxlength="1000" rows="2" /></label>
  <label>计划说明 <textarea v-model="model.description" maxlength="1000" rows="2" /></label>
  <div class="learn-fields">
    <label>开始日期 <input v-model="model.startDate" required type="date" /></label>
    <label>结束日期 <input v-model="model.endDate" required type="date" :min="model.startDate" /></label>
    <label>每日可用分钟 <input v-model.number="model.dailyMinutes" type="number" min="5" max="600" required /></label>
  </div>
</template>
