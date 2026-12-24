<script setup lang="ts">
import { useRoute, useRouter } from 'vue-router';
import AppIcon from '@/shared/components/AppIcon.vue';

const route = useRoute();
const router = useRouter();
const description: Record<string, string> = {
  '/chat': '在这里与 AI 多轮对话，梳理课程内容和学习问题。',
  '/knowledge': '上传 PDF 和课程资料，建立自己的学习知识库。',
  '/recording': '记录课堂内容，后续接入转录与知识总结。',
  '/ocr': '上传图片并提取板书、题目和学习资料中的文字。',
  '/notes': '整理学习笔记，沉淀可复用的知识内容。',
  '/bot': '管理 QQ Bot 接入和学习助手配置。',
  '/scheduler': '创建学习提醒与自动化复习任务。',
  '/notifications': '集中查看学习提醒和系统消息。',
  '/providers': '配置 AI 模型供应商和默认模型。',
  '/settings': '调整主题、语言和学习偏好。',
  '/profile': '管理你的 StudyFlow 个人资料。'
};
</script>

<template>
  <section class="placeholder-page">
    <div class="placeholder-icon"><AppIcon name="layers" :size="26" /></div>
    <p class="placeholder-kicker">StudyFlow module</p>
    <h2>{{ route.meta.title }}</h2>
    <p>{{ description[route.path] || '这个功能正在整理中。' }}</p>
    <span class="placeholder-status">界面开发中 · 后端接口待接入</span>
    <button type="button" @click="router.push('/dashboard')">返回学习工作台</button>
  </section>
</template>

<style scoped>
.placeholder-page { display: flex; min-height: 420px; flex-direction: column; align-items: center; justify-content: center; padding: 32px; border: 1px solid var(--line); border-radius: 16px; background: var(--surface); text-align: center; }
.placeholder-icon { display: grid; width: 56px; height: 56px; place-items: center; border-radius: 15px; color:var(--text-brand); background: var(--accent-soft); }
.placeholder-kicker { margin: 18px 0 7px; color: var(--text-faint); font-size:var(--font-size-xs); letter-spacing: .1em; text-transform: uppercase; }
.placeholder-page h2 { margin: 0; color: var(--text); font-size:var(--font-size-3xl); }.placeholder-page > p:not(.placeholder-kicker) { max-width: 380px; margin: 10px 0 15px; color: var(--text-soft); font-size:var(--font-size-base); line-height: 1.7; }
.placeholder-status { padding: 6px 9px; border-radius: 6px; color: var(--text-faint); background: var(--surface-muted); font-size:var(--font-size-xs); }.placeholder-page button { margin-top: 20px; padding: 9px 13px; border: 0; border-radius: 8px; color: #fff; background: var(--accent); cursor: pointer; font-size:var(--font-size-base); }
</style>
