import { apiRequest } from '@/shared/api/client';
import type { RecordingRecord, RecordingStatistics } from '../types/recording.types';

export const recordingApi = {
  statistics: () => apiRequest<RecordingStatistics>('/recordings/statistics'),
  capabilities: () => apiRequest<{ asr: boolean; summary: boolean; maxFileSize?: number }>('/recordings/capabilities'),
  create: (payload: Partial<RecordingRecord>) => apiRequest<RecordingRecord>('/recordings', { method: 'POST', body: JSON.stringify(payload) }),
  list: (query = '') => apiRequest<RecordingRecord[]>(`/recordings${query ? `?${query}` : ''}`),
  detail: (id: string) => apiRequest<RecordingRecord>(`/recordings/${id}`),
  update: (id: string, payload: Partial<RecordingRecord>) => apiRequest<RecordingRecord>(`/recordings/${id}`, { method: 'PATCH', body: JSON.stringify(payload) }),
  remove: (id: string) => apiRequest<void>(`/recordings/${id}`, { method: 'DELETE' }),
  upload: (id: string, file: Blob) => apiRequest<RecordingRecord>(`/recordings/${id}/audio`, { method: 'POST', body: file }),
  transcribe: (id: string, language: string) => apiRequest<void>(`/recordings/${id}/transcription`, { method: 'POST', body: JSON.stringify({ language }) }),
  summarize: (id: string) => apiRequest<void>(`/recordings/${id}/ai/summary`, { method: 'POST' }),
  export: (id: string, format: string) => apiRequest<Blob>(`/recordings/${id}/export`, { method: 'POST', body: JSON.stringify({ format }) })
};
