<script setup lang="ts">
import AppIcon from '@/shared/components/AppIcon.vue';
import type { BotStatistics } from '../types/qq-bot.types';
import { duration } from '../utils/format';
defineProps<{ statistics: BotStatistics }>();
</script>
<template>
  <div class="bot-stat-grid">
    <article class="bot-stat"><span class="bot-stat-icon blue"><AppIcon name="bot" :size="18" /></span><div><small>机器人总数</small><strong>{{ statistics.totalBots }}</strong><em>已添加的机器人</em></div></article>
    <article class="bot-stat"><span class="bot-stat-icon green"><AppIcon name="check" :size="18" /></span><div><small>在线机器人</small><strong>{{ statistics.onlineBots }}</strong><em>当前正常运行</em></div></article>
    <article class="bot-stat"><span class="bot-stat-icon purple"><AppIcon name="message" :size="18" /></span><div><small>今日消息</small><strong>{{ statistics.todayMessages }}</strong><em>接收 {{ statistics.todayReceived ?? '-' }} · 发送成功 {{ statistics.todaySent ?? '-' }}</em></div></article>
    <article class="bot-stat"><span class="bot-stat-icon orange"><AppIcon name="clock" :size="18" /></span><div><small>平均响应时间</small><strong>{{ duration(statistics.averageResponseMs) }}</strong><em>北京时间今日成功的 AI 回复</em></div></article>
  </div>
</template>
