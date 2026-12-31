import { apiRequest } from '@/shared/api/client';
import type { BotCreatePayload, BotMessage, BotStatistics, QQBot, HistoryKind, HistoryFilter, HistoryPage, ClearHistory } from '../types/qq-bot.types';

type MessageResult = Omit<BotMessage, 'source'> & { chatType: BotMessage['source'] };
function message(row: MessageResult): BotMessage { return { ...row, source: row.chatType }; }

export const qqBotApi = {
  async list(): Promise<QQBot[]> { return apiRequest<QQBot[]>('/bots'); },
  async statistics(): Promise<BotStatistics> { return apiRequest<BotStatistics>('/bots/statistics'); },
  async history(kind: HistoryKind, filter: HistoryFilter, page: number, signal: AbortSignal, pageSize = 12): Promise<HistoryPage> {
    const path = `/bots/${kind}/page?${new URLSearchParams({ ...filter, page: String(page), pageSize: String(pageSize) })}`;
    if (kind === 'logs') return apiRequest<HistoryPage>(path, { signal });
    const result = await apiRequest<Omit<HistoryPage, 'items'> & { items: MessageResult[] }>(path, { signal });
    return { ...result, items: result.items.map(message) };
  },
  async detail(id: string) { return message(await apiRequest<MessageResult>(`/bots/messages/${encodeURIComponent(id)}`)); },
  async deleteHistory(kind: HistoryKind, action: string[] | ClearHistory) {
    const path = `/bots/${kind}`;
    if (Array.isArray(action) && action.length === 1) return apiRequest<{ deletedCount: number }>(`${path}/${encodeURIComponent(action[0])}`, { method: 'DELETE' });
    return apiRequest<{ deletedCount: number }>(`${path}/${Array.isArray(action) ? 'batch-delete' : 'clear'}`, {
      method: 'POST', body: JSON.stringify(Array.isArray(action) ? { ids: action } : action)
    });
  },
  async create(payload: BotCreatePayload): Promise<QQBot> {
    return apiRequest<QQBot>('/bots', { method: 'POST', body: JSON.stringify(payload) });
  },
  async update(id: string, patch: Partial<QQBot>): Promise<QQBot> {
    return apiRequest<QQBot>(`/bots/${id}`, { method: 'PATCH', body: JSON.stringify(patch) });
  },
  async start(id: string): Promise<void> { return apiRequest(`/bots/${id}/start`, { method: 'POST' }); },
  async stop(id: string): Promise<void> { return apiRequest(`/bots/${id}/stop`, { method: 'POST' }); },
  async testConnection(id: string): Promise<{ message: string }> {
    return apiRequest<{ message: string }>(`/bots/${id}/test-connection`, { method: 'POST' });
  },
  async config(id: string): Promise<{ callbackUrl?: string; authStatus?: string; callbackStatus?: string }> {
    return apiRequest(`/bots/${id}/config`);
  },
  async testCredentials(payload: Pick<BotCreatePayload, 'appId' | 'appSecret' | 'environment'>): Promise<{ success: boolean; status: string; message: string; latencyMs: number }> {
    return apiRequest<{ success: boolean; status: string; message: string; latencyMs: number }>('/bots/test-connection', { method: 'POST', body: JSON.stringify(payload) });
  },
  async saveCapabilities(id: string, capabilities: Array<{ code: string; enabled: boolean }>): Promise<void> {
    await apiRequest(`/bots/${id}/capabilities`, { method: 'PUT', body: JSON.stringify(capabilities.map(item => ({ ...item, status: item.enabled ? 'AVAILABLE' : 'DISABLED' }))) });
  },
  async remove(id: string): Promise<void> { return apiRequest(`/bots/${id}`, { method: 'DELETE' }); },
};
