<script setup lang="ts">
import BotHistoryPanel from '../components/BotHistoryPanel.vue';
import BotFilterSelect from '../components/BotFilterSelect.vue';
import { duration } from '../utils/format';
import type { QQBot } from '../types/qq-bot.types';
defineProps<{ bots: QQBot[]; revision: number }>();
const emit = defineEmits<{ sync: [] }>();
const statuses = { received: '已接收', processing: '处理中', success: '成功', failed: '失败', ignored: '已忽略' };
const directions = { incoming: '接收', outgoing: '发送' };
const sources = { private: '私聊', group: '群聊' };
</script>
<template>
  <BotHistoryPanel kind="messages" :bots="bots" :revision="revision" @sync="emit('sync')">
    <template #filters="{ filters }">
      <BotFilterSelect v-model="filters.source" label="全部来源" :options="sources" />
      <BotFilterSelect v-model="filters.direction" label="全部方向" :options="directions" />
      <BotFilterSelect v-model="filters.status" label="全部状态" :options="statuses" />
    </template>
    <template #head>
      <th style="width: 130px">机器人</th><th style="width: 135px">发送者</th><th>消息摘要</th>
      <th style="width: 62px">方向</th><th style="width: 62px">来源</th><th style="width: 84px">状态</th><th style="width: 96px">响应耗时</th>
    </template>
    <template #cells="{ row, botName }">
      <template v-if="'content' in row">
        <td :title="botName">{{ botName }}</td><td :title="row.senderDisplayName">{{ row.senderDisplayName }}</td>
        <td>{{ row.content || row.errorCode || '无文本' }}</td><td>{{ directions[row.direction] }}</td><td>{{ sources[row.source] }}</td>
        <td><span class="message-status" :class="row.status">{{ statuses[row.status] }}</span></td><td>{{ duration(row.responseTimeMs) }}</td>
      </template>
    </template>
  </BotHistoryPanel>
</template>
