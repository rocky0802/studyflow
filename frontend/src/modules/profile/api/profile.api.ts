import { apiDownload, apiRequest, apiUpload } from '@/shared/api/client';
import type { AccountBinding, BindingCode, DataCounts, DeleteResult, DeletionChallenge, EmailChangeRequest, ExportJob, ExportRequest, LearningProfile, LoginRecord, LoginSession, PageResult, PasswordChangeRequest, UserProfile, UserStatistics } from '../types/profile.types';

// Preview is only enabled for isolated UI work. Live accounts use the API by default.
export const profileDemoMode = import.meta.env.VITE_PROFILE_MODE === 'demo';
const root = '/users/me';
const json = (method: string, body?: unknown): RequestInit => ({ method, ...(body === undefined ? {} : { body: JSON.stringify(body) }) });
export const profileApi = {
  me: () => apiRequest<UserProfile>(root),
  update: (body: Pick<UserProfile, 'username' | 'bio'>) => apiRequest<UserProfile>(root, json('PATCH', body)),
  uploadAvatar: (file: File, progress: (percent: number) => void, signal: AbortSignal) => {
    const body = new FormData();
    body.append('file', file);
    return apiUpload<UserProfile>(`${root}/avatar`, body, progress, signal);
  },
  deleteAvatar: () => apiRequest<UserProfile>(`${root}/avatar`, json('DELETE')),
  statistics: () => apiRequest<UserStatistics>(`${root}/statistics`),
  learning: () => apiRequest<LearningProfile>(`${root}/learning-profile`),
  saveLearning: (body: LearningProfile) => apiRequest<LearningProfile>(`${root}/learning-profile`, json('PUT', body)),
  changePassword: (body: PasswordChangeRequest) => apiRequest<void>(`${root}/password/change`, json('POST', body)),
  requestEmailVerification: () => apiRequest<DeletionChallenge>(`${root}/email/verification-code`, json('POST')),
  verifyEmail: (body: { requestId: string; code: string }) => apiRequest<UserProfile>(`${root}/email/verify`, json('POST', body)),
  requestEmail: (body: EmailChangeRequest) => apiRequest<{ requestId: string; expiresAt: string }>(`${root}/email/change/request`, json('POST', body)),
  confirmEmail: (body: { requestId: string; code: string }) => apiRequest<UserProfile>(`${root}/email/change/confirm`, json('POST', body)),
  sessions: () => apiRequest<LoginSession[]>(`${root}/sessions`),
  revokeOthers: () => apiRequest<void>(`${root}/sessions/others`, json('DELETE')),
  revokeSession: (id: string) => apiRequest<void>(`${root}/sessions/${encodeURIComponent(id)}`, json('DELETE')),
  history: (page: number) => apiRequest<PageResult<LoginRecord>>(`${root}/login-history?page=${page}&pageSize=5`),
  bindings: () => apiRequest<AccountBinding[]>(`${root}/bindings`),
  qqBots: () => apiRequest<import('../types/profile.types').BindingBot[]>(`${root}/bindings/qq/bots`),
  qqCode: (botId: string) => apiRequest<BindingCode>(`${root}/bindings/qq/code?botId=${encodeURIComponent(botId)}`, json('POST')),
  qqStatus: () => apiRequest<AccountBinding>(`${root}/bindings/qq/status`),
  unbindQQ: () => apiRequest<void>(`${root}/bindings/qq`, json('DELETE')),
  dataCounts: () => apiRequest<DataCounts>(`${root}/data/statistics`),
  exportData: (body: ExportRequest) => apiRequest<ExportJob>(`${root}/data/export`, json('POST', body)),
  exportStatus: (id: string) => apiRequest<ExportJob>(`${root}/data/export/${encodeURIComponent(id)}`),
  downloadExport: (id: string) => apiDownload(`${root}/data/export/${encodeURIComponent(id)}/download`),
  deleteConversations: () => apiRequest<DeleteResult>(`${root}/data/delete`, json('POST', { type: 'conversations', scope: 'all', confirmation: 'DELETE_CONVERSATIONS' })),
  requestDeletion: (currentPassword: string) => apiRequest<DeletionChallenge>(`${root}/deletion/request`, json('POST', { currentPassword })),
  confirmDeletion: (requestId: string, confirmation: string) => apiRequest<void>(`${root}/deletion/confirm`, json('POST', { requestId, confirmation }))
};
export function requireProfileBackend() {
  if (profileDemoMode) throw new Error('此操作需要账户管理后端接口，当前本地预览模式暂不支持。');
}
