import { apiDownload, apiRequest as sharedRequest } from '@/shared/api/client';
import type { OcrCapabilities, OcrEngine, OcrHistoryQuery, OcrMode, OcrPage, OcrProfile, OcrResult, OcrSettings, OcrTask } from '../types/ocr.types';
const id = encodeURIComponent;
const deadline = (signal?: AbortSignal, ms = 20000) => signal ? AbortSignal.any([signal, AbortSignal.timeout(ms)]) : AbortSignal.timeout(ms);
const apiRequest = <T>(path: string, options: RequestInit = {}) => sharedRequest<T>(path, { ...options, signal: deadline(options.signal || undefined, path.startsWith('/ocr/files?') ? 120000 : 20000) });
const json = (method: string, body: unknown, signal?: AbortSignal, key?: string): RequestInit => ({ method, body: JSON.stringify(body), signal, headers: key ? { 'Idempotency-Key': key } : undefined });
export const ocrApi = {
  capabilities: (signal?: AbortSignal) => apiRequest<OcrCapabilities>('/ocr/capabilities', { signal }),
  engines: (signal?: AbortSignal) => apiRequest<OcrEngine[]>('/ocr/engines', { signal }),
  upload(file: File, key: string, signal: AbortSignal) {
    return apiRequest<{ id: string }>(`/ocr/files?${new URLSearchParams({ filename: file.name })}`, {
      method: 'POST', body: file, signal, headers: { 'Content-Type': 'application/octet-stream', 'Idempotency-Key': key },
    });
  },
  image: (fileId: string, signal?: AbortSignal) => apiDownload(`/ocr/files/${id(fileId)}`, deadline(signal)),
  create: (fileId: string, settings: OcrSettings, key: string, signal: AbortSignal) => apiRequest<OcrTask>('/ocr/tasks', json('POST', { fileId, ...settings, consent: true }, signal, key)),
  test: (engineId: string, profile: OcrProfile, mode: OcrMode, language: string, revision: string, key: string, signal?: AbortSignal) =>
    apiRequest<OcrTask>(`/ocr/engines/${id(engineId)}/test`, json('POST', { profile, mode, language, revision, consent: true }, signal, key)),
  tasks: (query: OcrHistoryQuery, signal?: AbortSignal) => apiRequest<OcrPage<OcrTask>>(`/ocr/tasks?${new URLSearchParams({ ...query, page: String(query.page), pageSize: '10' })}`, { signal }),
  async historyEngines(signal?: AbortSignal) {
    const value = await apiRequest<Pick<OcrEngine, 'id' | 'name'>[]>('/ocr/history/engines', { signal });
    if (!Array.isArray(value) || !value.every(item => typeof item?.id === 'string' && typeof item?.name === 'string')) {
      throw new Error('历史引擎接口返回格式不正确。');
    }
    return value;
  },
  task: (taskId: string, signal?: AbortSignal) => apiRequest<OcrTask>(`/ocr/tasks/${id(taskId)}`, { signal }),
  cancel: (taskId: string, signal?: AbortSignal) => apiRequest<OcrTask>(`/ocr/tasks/${id(taskId)}/cancel`, { method: 'POST', signal }),
  retry: (taskId: string, key: string, signal?: AbortSignal) => apiRequest<OcrTask>(`/ocr/tasks/${id(taskId)}/retry`, json('POST', { consent: true }, signal, key)),
  result: (taskId: string, signal?: AbortSignal) => apiRequest<OcrResult>(`/ocr/tasks/${id(taskId)}/result`, { signal }),
  saveResult: (taskId: string, result: Pick<OcrResult, 'editedText' | 'latex' | 'formulas' | 'tables' | 'questions' | 'version'>, signal?: AbortSignal) => apiRequest<OcrResult>(`/ocr/tasks/${id(taskId)}/result`, json('PATCH', result, signal)),
  remove: (taskId: string, deleteSource: boolean) => apiRequest<void>(`/ocr/tasks/${id(taskId)}?deleteSource=${deleteSource}`, { method: 'DELETE' }),
  export: (taskId: string, format: string, signal?: AbortSignal) => apiDownload(`/ocr/tasks/${id(taskId)}/export?${new URLSearchParams({ format })}`, deadline(signal)),
  statistics: () => apiRequest<{ total: number; completed: number; failed: number }>('/ocr/statistics'),
};
