import { apiRequest } from '@/shared/api/client';
import type { ChatSettings, LearningSettings, ModelPreferences } from '../types/settings.types';

export const modelDefaults = (value?: ModelPreferences) => apiRequest<Record<keyof ModelPreferences,string|null>>(
  '/ai/models/preferences', value ? { method:'PUT', body:JSON.stringify(value) } : {});

export const getChatSettings = () => apiRequest<ChatSettings>('/settings/chat');
export const saveChatSettings = (value: ChatSettings) => apiRequest<ChatSettings>('/settings/chat', { method: 'PUT', body: JSON.stringify(value) });
export const resetChatSettings = (revision: number) => apiRequest<ChatSettings>(`/settings/chat/reset?revision=${revision}`, { method: 'POST' });

export interface MemorySummary { summary: string; version: number; revision: number; generation: number; status: 'EMPTY' | 'READY' | 'GENERATING' | 'FAILED' | 'UNAVAILABLE'; updatedAt: string | null; enabled: boolean }
export const getLearningSettings = () => apiRequest<LearningSettings>('/settings/learning');
export const saveLearningSettings = (value: LearningSettings) => apiRequest<LearningSettings>('/settings/learning', { method: 'PUT', body: JSON.stringify(value) });
export const resetLearningSettings = (revision: number) => apiRequest<LearningSettings>(`/settings/learning/reset?revision=${revision}`, { method: 'POST' });
export const getMemorySummary = () => apiRequest<MemorySummary>('/settings/memory');
export const setMemoryEnabled = (enabled: boolean, version: number) => apiRequest<MemorySummary>('/settings/memory/enabled', { method: 'PUT', body: JSON.stringify({ enabled, version }) });
export const saveMemorySummary = (summary: string, version: number) => apiRequest<MemorySummary>('/settings/memory/summary', { method: 'PUT', body: JSON.stringify({ summary, version }) });
export const refreshMemorySummary = (version: number) => apiRequest<MemorySummary>(`/settings/memory/refresh?version=${version}`, { method: 'POST', signal: AbortSignal.timeout(45000) });
export const clearMemory = (version: number) => apiRequest<MemorySummary>(`/settings/memory?version=${version}`, { method: 'DELETE' });
export const getPoints = (kind: 'audio' | 'document', id: string, generate = false) =>
  apiRequest<{ status: MemorySummary['status']; content: string | null }>(`/settings/learning/points/${kind}/${encodeURIComponent(id)}`,
    generate ? { method: 'POST', signal: AbortSignal.timeout(45000) } : {});
