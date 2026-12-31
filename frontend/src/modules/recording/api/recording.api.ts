import { apiDownload, apiRequest } from '@/shared/api/client';
import type { RecordingRecord, RecordingStatistics } from '../types/recording.types';

export const recordingApi = {
  statistics: () => apiRequest<RecordingStatistics>('/recordings/statistics'),
  capabilities: () => apiRequest<{ asr: boolean; summary: boolean; maxFileSize?: number }>('/recordings/capabilities'),
  create: (payload: Partial<RecordingRecord>) => apiRequest<RecordingRecord>('/recordings', { method: 'POST', body: JSON.stringify(payload) }),
  list: (query = '') => apiRequest<RecordingRecord[]>(`/recordings${query ? `?${query}` : ''}`),
  detail: (id: string) => apiRequest<RecordingRecord>(`/recordings/${id}`),
  update: (id: string, payload: Partial<RecordingRecord>) => apiRequest<RecordingRecord>(`/recordings/${id}`, { method: 'PATCH', body: JSON.stringify(payload) }),
  remove: (id: string) => apiRequest<void>(`/recordings/${id}`, { method: 'DELETE' }),
  upload: (id: string, file: Blob) => apiRequest<RecordingRecord>(`/recordings/${id}/audio`, { method: 'POST', body: file, headers: { 'Content-Type': 'application/octet-stream' }, signal: AbortSignal.timeout(120000) }),
  audio: (id: string) => apiDownload(`/recordings/${id}/audio`, AbortSignal.timeout(120000)),
  transcribe: (id: string, task: { language?: string; modelId?: string; autoSummary?: boolean; summaryModelId?: string }) => apiRequest<RecordingRecord>(`/recordings/${id}/transcription`, { method: 'POST', body: JSON.stringify(task) }),
  summarize: (id: string, type: 'summary'|'points'|'outline', modelId: string) => apiRequest<RecordingRecord>(`/recordings/${id}/ai/summary`, { method: 'POST', body: JSON.stringify({ type, modelId }) }),
  note: (id: string) => apiRequest<string>(`/recordings/${id}/note`, { method: 'POST' }),
  knowledge: (id: string, baseId: string) => apiRequest<string>(`/recordings/${id}/knowledge/${encodeURIComponent(baseId)}`, { method: 'POST' }),
  export: (id: string, format: string) => apiDownload(`/recordings/${id}/export`, undefined, { method: 'POST', body: JSON.stringify({ format }) })
};
