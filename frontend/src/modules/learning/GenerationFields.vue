<script setup lang="ts">
import ModelSelector from '@/shared/components/ModelSelector.vue';
import ResourcePicker from './ResourcePicker.vue';
import type { GenerationInput } from './api';
const model = defineModel<GenerationInput>({ required: true });
defineProps<{ recurring?: boolean; date: string }>();
</script>

<template>
  <label>学习目标 <textarea v-model.trim="model.goal" placeholder="例如：准备 Java 后端面试，每天 3 小时，规划未来 7 天的复习" required maxlength="2000" rows="4" /></label>
  <div class="learn-fields">
    <label>学习方向 <input v-model="model.direction" maxlength="120" /></label>
    <label>当前知识水平 <input v-model="model.level" maxlength="120" /></label>
    <label>学习周期（天） <input v-model.number="model.days" type="number" min="1" max="14" required /></label>
    <label>每日可用分钟 <input v-model.number="model.dailyMinutes" type="number" min="5" max="600" required /></label>
    <label v-if="!recurring">学习截止日期 <input v-model="model.deadline" type="date" :min="date" /></label>
    <div class="learn-stack"><span>计划生成模型</span><ModelSelector :model-id="model.modelId ?? ''" placeholder="使用默认聊天模型" @update:model-id="model.modelId = $event" />
      <button v-if="model.modelId" class="learn-button" type="button" @click="model.modelId = null">恢复默认模型</button></div>
  </div>
  <ResourcePicker v-model="model.resources" />
  <label class="learn-check"><input v-model="model.useHistory" type="checkbox" /> 参考近期学习记录与反馈</label>
  <label class="learn-check"><input v-model="model.useProfile" type="checkbox" /> 参考学习偏好和已授权给 AI 的学习档案</label>
  <small>只向所选模型发送生成所需的信息，以及你选择的资料片段。</small>
</template>
