<script setup lang="ts">
import type { BotStatus } from '../types/qq-bot.types';
defineProps<{ status: BotStatus }>();
const labels: Record<BotStatus, string> = { unconfigured: '未配置', stopped: '已停止', connecting: '连接中', running: '运行中', reconnecting: '重新连接中', error: '连接异常' };
</script>
<template><span class="bot-status" :class="`status-${status}`"><i></i>{{ labels[status] }}</span></template>
