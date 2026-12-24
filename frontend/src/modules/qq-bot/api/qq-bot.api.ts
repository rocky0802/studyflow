import { apiRequest } from '@/shared/api/client';
import { mockBots, mockLogs, mockMessages, mockStatistics } from '../mocks/qq-bot.mock';
import type { BotCreatePayload, BotLog, BotMessage, BotStatistics, QQBot } from '../types/qq-bot.types';

export const qqBotMockMode = import.meta.env.VITE_QQ_BOT_MOCK === 'true';

function delay<T>(value: T): Promise<T> { return new Promise(resolve => window.setTimeout(() => resolve(structuredClone(value)), 240)); }
function normalizeMessages(items: Array<Record<string, unknown>>): BotMessage[] {
  return items.map(item => ({
    id: String(item.id), botId: String(item.botId), direction: item.direction === 'outgoing' ? 'outgoing' : 'incoming',
    source: item.source === 'group' || item.chatType === 'group' ? 'group' : 'private',
    senderDisplayName: String(item.senderDisplayName || item.externalSenderId || 'QQ 用户'), content: String(item.content || ''),
    status: item.status === 'failed' ? 'failed' : item.status === 'success' ? 'success' : 'pending',
    responseTimeMs: typeof item.responseTimeMs === 'number' ? item.responseTimeMs : typeof item.latencyMs === 'number' ? item.latencyMs : undefined,
    createdAt: String(item.createdAt)
  }));
}

export const qqBotApi = {
  async list(): Promise<QQBot[]> { return qqBotMockMode ? delay(mockBots) : apiRequest<QQBot[]>('/bots'); },
  async statistics(): Promise<BotStatistics> { return qqBotMockMode ? delay(mockStatistics) : apiRequest<BotStatistics>('/bots/statistics'); },
  async messages(botIds: string[] = []): Promise<BotMessage[]> { return qqBotMockMode ? delay(mockMessages) : normalizeMessages((await Promise.all(botIds.map(id => apiRequest<Array<Record<string, unknown>>>(`/bots/${id}/messages`)))).flat()); },
  async logs(botIds: string[] = []): Promise<BotLog[]> { return qqBotMockMode ? delay(mockLogs) : (await Promise.all(botIds.map(id => apiRequest<BotLog[]>(`/bots/${id}/logs`)))).flat(); },
  async create(payload: BotCreatePayload): Promise<QQBot> {
    if (!qqBotMockMode) return apiRequest<QQBot>('/bots', { method: 'POST', body: JSON.stringify(payload) });
    const bot: QQBot = { id: `mock-${Date.now()}`, name: payload.name, description: payload.description, protocol: payload.protocol, status: 'unconfigured', modelId: payload.modelId, knowledgeBaseIds: [], capabilities: payload.capabilities || ['chat'], privateChatEnabled: payload.privateChatEnabled ?? true, groupChatEnabled: payload.groupChatEnabled ?? true, mentionRequired: payload.mentionRequired ?? true, createdAt: new Date().toISOString(), updatedAt: new Date().toISOString() };
    mockBots.unshift(bot); mockStatistics.totalBots += 1; return delay(bot);
  },
  async update(id: string, patch: Partial<QQBot>): Promise<QQBot> {
    if (!qqBotMockMode) return apiRequest<QQBot>(`/bots/${id}`, { method: 'PATCH', body: JSON.stringify(patch) });
    const bot = mockBots.find(item => item.id === id); if (!bot) throw new Error('机器人不存在'); Object.assign(bot, patch, { updatedAt: new Date().toISOString() }); return delay(bot);
  },
  async start(id: string): Promise<void> { if (!qqBotMockMode) return apiRequest(`/bots/${id}/start`, { method: 'POST' }); const bot = mockBots.find(item => item.id === id); if (bot) bot.status = 'running'; await delay(undefined); },
  async stop(id: string): Promise<void> { if (!qqBotMockMode) return apiRequest(`/bots/${id}/stop`, { method: 'POST' }); const bot = mockBots.find(item => item.id === id); if (bot) bot.status = 'stopped'; await delay(undefined); },
  async testConnection(id: string): Promise<{ message: string }> {
    if (qqBotMockMode) throw new Error('当前为演示模式，未执行真实连接测试');
    return apiRequest<{ message: string }>(`/bots/${id}/test-connection`, { method: 'POST' });
  },
  async saveCapabilities(id: string, capabilities: Array<{ code: string; enabled: boolean }>): Promise<void> {
    if (qqBotMockMode) return delay(undefined);
    await apiRequest(`/bots/${id}/capabilities`, { method: 'PUT', body: JSON.stringify(capabilities.map(item => ({ ...item, status: item.enabled ? 'AVAILABLE' : 'DISABLED' }))) });
  },
  async remove(id: string): Promise<void> { if (!qqBotMockMode) return apiRequest(`/bots/${id}`, { method: 'DELETE' }); const index = mockBots.findIndex(item => item.id === id); if (index >= 0) { mockBots.splice(index, 1); mockStatistics.totalBots = mockBots.length; mockStatistics.onlineBots = mockBots.filter(bot => bot.status === 'running').length; } await delay(undefined); },
  async clearLogs(): Promise<void> { if (!qqBotMockMode) return Promise.resolve(); mockLogs.splice(0, mockLogs.length); await delay(undefined); }
};
