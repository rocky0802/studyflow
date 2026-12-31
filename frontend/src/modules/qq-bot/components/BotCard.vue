<script setup lang="ts">
import AppIcon from '@/shared/components/AppIcon.vue';
import BotStatus from './BotStatus.vue';
import { botTime as date } from '../utils/format';
import type { QQBot } from '../types/qq-bot.types';
defineProps<{ bot: QQBot }>();
const emit = defineEmits<{ configure: [bot: QQBot]; logs: [bot: QQBot]; toggle: [bot: QQBot] }>();
const protocolLabels = { 'qq-official': 'QQ 官方机器人 API', onebot11: 'OneBot 11' };
const capabilityLabels: Record<string, string> = { chat: '智能问答', knowledge: '知识库问答', summary: '知识点总结', quiz: '智能出题', plan: '学习计划', reminder: '定时提醒', ocr: 'OCR 识别', notes: '学习笔记' };
</script>
<template>
  <article class="bot-card">
    <header class="bot-card-header"><div class="bot-avatar"><AppIcon name="bot" :size="22" /></div><div class="bot-card-title"><h3>{{ bot.name }}</h3><span>{{ protocolLabels[bot.protocol] }} · {{ bot.id }}</span></div><BotStatus :status="bot.status" /></header>
    <p class="bot-description">{{ bot.description || '还没有添加描述。' }}</p>
    <p v-if="bot.status === 'error' && bot.statusReason" class="bot-error">{{ bot.statusReason }}</p>
    <div class="bot-meta-grid"><div><small>绑定模型</small><strong>{{ bot.modelId || '跟随默认聊天模型' }}</strong></div><div><small>消息接收</small><strong>{{ bot.privateChatEnabled ? '私聊' : '' }}{{ bot.privateChatEnabled && bot.groupChatEnabled ? '、' : '' }}{{ bot.groupChatEnabled ? '群聊' : '' }}{{ bot.groupChatEnabled && bot.mentionRequired ? '（需 @）' : '' }}</strong></div><div><small>运行时间</small><strong>{{ date(bot.startedAt) }}</strong></div><div><small>最近心跳</small><strong>{{ date(bot.lastHeartbeatAt) }}</strong></div></div>
    <div class="bot-capabilities"><span v-for="key in bot.capabilities.slice(0, 4)" :key="key">{{ capabilityLabels[key] }}</span><span v-if="bot.capabilities.length > 4">+{{ bot.capabilities.length - 4 }}</span></div>
    <footer class="bot-card-actions"><button type="button" class="button-secondary" @click="emit('configure', bot)"><AppIcon name="settings" :size="15" />配置</button><button type="button" class="button-ghost" @click="emit('logs', bot)"><AppIcon name="list" :size="15" />查看日志</button><button type="button" class="button-ghost bot-toggle" @click="emit('toggle', bot)"><AppIcon :name="bot.status === 'running' || bot.desiredState === 'RUNNING' ? 'close' : 'play'" :size="15" />{{ bot.status === 'running' || bot.desiredState === 'RUNNING' ? '停止' : '启动' }}</button></footer>
  </article>
</template>
