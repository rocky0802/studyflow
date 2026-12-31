<script setup lang="ts">
import BotHistoryPanel from '../components/BotHistoryPanel.vue';
import BotFilterSelect from '../components/BotFilterSelect.vue';
import type { QQBot } from '../types/qq-bot.types';
defineProps<{ bots: QQBot[]; revision: number; initialBot: string }>();
const emit = defineEmits<{ sync: [] }>();
</script>
<template>
  <BotHistoryPanel kind="logs" :initial-bot="initialBot" :bots="bots" :revision="revision" @sync="emit('sync')">
    <template #filters="{ filters, categories }">
      <BotFilterSelect v-model="filters.level" label="全部级别" :options="{ DEBUG: 'DEBUG', INFO: 'INFO', WARN: 'WARN', ERROR: 'ERROR' }" />
      <BotFilterSelect v-model="filters.category" label="全部类型" :options="categories" />
    </template>
    <template #head>
      <th style="width: 74px">级别</th><th style="width: 205px">事件类型</th><th style="width: 150px">机器人</th><th>日志内容</th>
    </template>
    <template #cells="{ row, botName }">
      <template v-if="'message' in row">
        <td><span class="log-level" :class="row.level.toLowerCase()">{{ row.level }}</span></td>
        <td :title="row.category">{{ row.category }}</td><td :title="botName">{{ botName }}</td><td :title="row.message">{{ row.message }}</td>
      </template>
    </template>
  </BotHistoryPanel>
</template>
