import { computed, ref } from 'vue';
import { qqBotApi } from '../api/qq-bot.api';
import type { BotCreatePayload, BotLog, BotMessage, BotStatistics, QQBot } from '../types/qq-bot.types';

export function useQQBots() {
  const bots = ref<QQBot[]>([]); const statistics = ref<BotStatistics>({ totalBots: 0, onlineBots: 0, todayMessages: 0, averageResponseMs: null });
  const messages = ref<BotMessage[]>([]); const logs = ref<BotLog[]>([]); const loading = ref(false); const error = ref('');
  const onlineBots = computed(() => bots.value.filter(bot => bot.status === 'running'));
  async function refresh() { loading.value = true; error.value = ''; try { const nextBots = await qqBotApi.list(); const botIds = nextBots.map(bot => bot.id); const [nextStatistics, nextMessages, nextLogs] = await Promise.all([qqBotApi.statistics(), qqBotApi.messages(botIds), qqBotApi.logs(botIds)]); bots.value = nextBots; statistics.value = nextStatistics; messages.value = nextMessages; logs.value = nextLogs; } catch (cause) { error.value = cause instanceof Error ? cause.message : '加载 QQ Bot 数据失败'; } finally { loading.value = false; } }
  async function create(payload: BotCreatePayload) { await qqBotApi.create(payload); await refresh(); }
  async function toggle(bot: QQBot) { if (bot.status === 'running') await qqBotApi.stop(bot.id); else await qqBotApi.start(bot.id); await refresh(); }
  async function update(id: string, patch: Partial<QQBot>) { await qqBotApi.update(id, patch); await refresh(); }
  async function saveCapabilities(id: string, capabilities: Array<{ code: string; enabled: boolean }>) { await qqBotApi.saveCapabilities(id, capabilities); await refresh(); }
  async function remove(id: string) { await qqBotApi.remove(id); await refresh(); }
  async function clearLogs() { await qqBotApi.clearLogs(); logs.value = []; }
  return { bots, onlineBots, statistics, messages, logs, loading, error, refresh, create, toggle, update, saveCapabilities, remove, clearLogs };
}
