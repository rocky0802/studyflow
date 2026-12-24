import { apiRequest } from '@/shared/api/client';
import { storageKeys } from '@/shared/constants/storageKeys';
import type { RecordingRecord, RecordingStatistics } from '../types/recording.types';

const baseUrl = (import.meta.env.VITE_API_BASE_URL || '/api').replace(/\/$/, '');

/** 二进制传输（音频流 / 导出文件）不能走 JSON 信封，这里单独处理鉴权和错误。 */
async function binary(path: string, options: RequestInit = {}): Promise<Response> {
  const token = localStorage.getItem(storageKeys.accessToken);
  const response = await fetch(`${baseUrl}${path}`, {
    ...options,
    headers: { ...(token ? { Authorization: `Bearer ${token}` } : {}), ...options.headers }
  });
  if (!response.ok) throw new Error(`请求失败（${response.status}），请稍后重试。`);
  return response;
}

async function jsonBody<T>(response: Response): Promise<T> {
  const body: unknown = await response.json().catch(() => null);
  const envelope = body && typeof body === 'object' ? body as { success?: boolean; message?: string; data?: T } : undefined;
  if (envelope?.success === false) throw new Error(envelope.message || '服务请求失败，请重试。');
  return (envelope?.data ?? body) as T;
}

export const recordingApi = {
  statistics: () => apiRequest<RecordingStatistics>('/recordings/statistics'),
  capabilities: () => apiRequest<{ asr: boolean; summary: boolean; maxFileSize?: number }>('/recordings/capabilities'),
  create: (payload: Partial<RecordingRecord> & { id?: string; language?: string }) => apiRequest<RecordingRecord>('/recordings', { method: 'POST', body: JSON.stringify(payload) }),
  list: (query = '') => apiRequest<RecordingRecord[]>(`/recordings${query ? `?${query}` : ''}`),
  detail: (id: string) => apiRequest<RecordingRecord>(`/recordings/${id}`),
  update: (id: string, payload: Partial<RecordingRecord>) => apiRequest<RecordingRecord>(`/recordings/${id}`, { method: 'PATCH', body: JSON.stringify(payload) }),
  remove: (id: string) => apiRequest<void>(`/recordings/${id}`, { method: 'DELETE' }),
  upload: async (id: string, file: Blob) => jsonBody<RecordingRecord>(await binary(`/recordings/${id}/audio`, {
    method: 'POST',
    headers: { 'Content-Type': file.type || 'application/octet-stream' },
    body: file
  })),
  audio: async (id: string) => (await binary(`/recordings/${id}/audio`)).blob(),
  transcribe: (id: string, language: string) => apiRequest<RecordingRecord>(`/recordings/${id}/transcription`, { method: 'POST', body: JSON.stringify({ language }) }),
  summarize: (id: string) => apiRequest<RecordingRecord>(`/recordings/${id}/ai/summary`, { method: 'POST' }),
  export: async (id: string, format: string) => (await binary(`/recordings/${id}/export`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ format })
  })).blob()
};
