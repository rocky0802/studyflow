<script setup lang="ts">
import AppIcon from './AppIcon.vue';
import deepseek from '@/assets/icons/deepseek.svg';
import openai from '@/assets/icons/openai.svg';
import anthropic from '@/assets/icons/anthropic.svg';
import gemini from '@/assets/icons/gemini.svg';
import qwen from '@/assets/icons/qwen.svg';
import zhipu from '@/assets/icons/zhipu.svg';
import siliconflow from '@/assets/icons/siliconflow.svg';
import ollama from '@/assets/icons/ollama.svg';
defineProps<{ preset?: string }>();
const logos: Record<string, string> = { deepseek, openai, anthropic, gemini, qwen, zhipu, siliconflow, ollama };
</script>
<template>
  <span class="provider-logo" :class="{ monochrome: ['openai', 'anthropic', 'ollama'].includes(preset || '') }">
    <img v-if="preset && logos[preset]" :src="logos[preset]" alt="" width="18" height="18" />
    <AppIcon v-else name="layers" :size="18" />
  </span>
</template>
<style scoped>
.provider-logo{display:inline-grid;width:24px;height:24px;flex:0 0 24px;place-items:center;color:var(--text-brand)}
.provider-logo img{display:block;max-width:100%;object-fit:contain}
[data-theme='dark'] .monochrome img{filter:invert(1)}
</style>
