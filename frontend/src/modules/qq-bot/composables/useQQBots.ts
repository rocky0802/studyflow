import { computed, ref, onUnmounted } from 'vue';
import { qqBotApi } from '../api/qq-bot.api';
import type { BotCreatePayload, BotStatistics, QQBot } from '../types/qq-bot.types';

export function useQQBots() {
  const bots = ref<QQBot[]>([]); const statistics = ref<BotStatistics>({ totalBots: 0, onlineBots: 0, todayMessages: 0, averageResponseMs: null });
  const loading = ref(false); const error = ref('');
  let version = 0;
  const timer = setInterval(() => { if (!document.hidden && !loading.value) void fetchBots(true); }, 15000);
  onUnmounted(() => { version++; clearInterval(timer); });
  const onlineBots = computed(() => bots.value.filter(bot => bot.status === 'running'));
  function refresh() { return fetchBots(false); }
  async function fetchBots(silent: boolean) {
    const request = ++version;
    if (!silent) loading.value = true;
    error.value = '';
    try {
      const [list, stats] = await Promise.all([qqBotApi.list(), silent ? statistics.value : qqBotApi.statistics()]);
      if (request === version) { bots.value = list; statistics.value = { ...stats, totalBots: list.length, onlineBots: onlineBots.value.length }; }
    } catch (cause) {
      if (request === version) error.value = cause instanceof Error ? cause.message : '加载 QQ Bot 数据失败';
    } finally { if (request === version) loading.value = false; }
  }
  async function create(payload: BotCreatePayload) {
    await qqBotApi.create(payload);
    await refresh();
  }
  async function toggle(bot: QQBot) {
    error.value = '';
    try {
      if (bot.status === 'running' || bot.desiredState === 'RUNNING') await qqBotApi.stop(bot.id);
      else await qqBotApi.start(bot.id);
      await refresh();
    } catch (cause) {
      error.value = cause instanceof Error ? cause.message : '机器人启动或停止失败，请重试';
    }
  }
  async function update(id: string, patch: Partial<QQBot>) { await qqBotApi.update(id, patch); await refresh(); }
  async function saveCapabilities(id: string, capabilities: Array<{ code: string; enabled: boolean }>) { await qqBotApi.saveCapabilities(id, capabilities); await refresh(); }
  async function remove(id: string) { await qqBotApi.remove(id); await refresh(); }
  return { bots, onlineBots, statistics, loading, error, refresh, create, toggle, update, saveCapabilities, remove };
}
