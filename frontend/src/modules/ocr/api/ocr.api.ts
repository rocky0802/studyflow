import { apiRequest as sharedRequest } from '@/shared/api/client';
import type { OcrCapabilities, OcrEngine, OcrHistoryQuery, OcrPage, OcrResult, OcrSettings, OcrTask } from '../types/ocr.types';
const id = encodeURIComponent;
const apiRequest = <T>(path: string, options: RequestInit = {}) => sharedRequest<T>(path, { ...options, signal: options.signal ? AbortSignal.any([options.signal, AbortSignal.timeout((path === '/ocr/files' || path === '/ocr/tasks') ? 120000 : 20000)]) : undefined });
const json = (method: string, body: unknown, signal?: AbortSignal): RequestInit => ({ method, body: JSON.stringify(body), signal });
export const ocrApi = {
  capabilities: (signal?: AbortSignal) => apiRequest<OcrCapabilities>('/ocr/capabilities', { signal }),
  engines: (signal?: AbortSignal) => apiRequest<OcrEngine[]>('/ocr/engines', { signal }),
  upload(file: File, signal: AbortSignal) {
    const body = new FormData(); body.append('file', file);
    return apiRequest<{ id: string }>('/ocr/files', { method: 'POST', body, signal });
  },
  create: (fileId: string, settings: OcrSettings, signal: AbortSignal) => apiRequest<OcrTask>('/ocr/tasks', json('POST', { fileId, ...settings }, signal)),
  tasks: (query: OcrHistoryQuery, signal?: AbortSignal) => apiRequest<OcrPage<OcrTask>>(`/ocr/tasks?${new URLSearchParams({ ...query, page: String(query.page), pageSize: '10' })}`, { signal }),
  task: (taskId: string, signal?: AbortSignal) => apiRequest<OcrTask>(`/ocr/tasks/${id(taskId)}`, { signal }),
  cancel: (taskId: string) => apiRequest<OcrTask>(`/ocr/tasks/${id(taskId)}/cancel`, { method: 'POST' }),
  retry: (taskId: string, signal?: AbortSignal) => apiRequest<OcrTask>(`/ocr/tasks/${id(taskId)}/retry`, { method: 'POST', signal }),
  result: (taskId: string, signal?: AbortSignal) => apiRequest<OcrResult>(`/ocr/tasks/${id(taskId)}/result`, { signal }),
  saveResult: (taskId: string, result: Pick<OcrResult, 'editedText' | 'latex' | 'formulas' | 'tables' | 'questions' | 'version'>) => apiRequest<OcrResult>(`/ocr/tasks/${id(taskId)}/result`, json('PATCH', result)),
  remove: (taskId: string, deleteSource: boolean) => apiRequest<void>(`/ocr/tasks/${id(taskId)}?deleteSource=${deleteSource}`, { method: 'DELETE' }),
  process: (taskId: string, body: { modelId: string; instruction: string; content: string }, signal: AbortSignal) => apiRequest<{ content: string }>(`/ocr/tasks/${id(taskId)}/ai/process`, json('POST', body, signal)),
  export: (taskId: string, format: string, content: string) => apiRequest<{ downloadUrl: string }>(`/ocr/tasks/${id(taskId)}/export`, json('POST', { format, content })),
  statistics: () => apiRequest<{ total: number; completed: number; failed: number }>('/ocr/statistics'),
};
