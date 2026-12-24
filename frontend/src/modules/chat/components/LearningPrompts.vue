<script setup lang="ts">
import AppIcon from '@/shared/components/AppIcon.vue';
const emit = defineEmits<{ choose: [prompt: string] }>();
const prompts = [
  { title: '总结知识点', description: '提炼课程核心内容', icon: 'book', tone: 'indigo', prompt: '请帮我总结以下课程的核心知识点，梳理概念、重点与相互联系：\n' },
  { title: '分析学习资料', description: '阅读 PDF 与文档', icon: 'file', tone: 'blue', prompt: '请帮我分析学习资料，提炼主要观点、关键概念与值得复习的内容。以下是资料文本：\n' },
  { title: '制定学习计划', description: '合理安排学习时间', icon: 'clock', tone: 'amber', prompt: '请帮我制定一个可执行的学习计划。我的学习目标、可用时间和当前基础分别是：\n' },
  { title: '生成复习题', description: '检验知识掌握程度', icon: 'note', tone: 'green', prompt: '请根据以下知识点生成复习题，涵盖基础理解与综合应用，并将参考答案放在最后：\n' }
] as const;
</script>
<template>
  <div class="prompt-grid" aria-label="快捷学习场景"><button v-for="prompt in prompts" :key="prompt.title" type="button" @click="emit('choose', prompt.prompt)"><span class="prompt-icon" :class="prompt.tone"><AppIcon :name="prompt.icon" :size="20" /></span><span class="prompt-copy"><strong>{{ prompt.title }}</strong><small>{{ prompt.description }}</small></span><AppIcon name="arrow" :size="16" /></button></div>
</template>
