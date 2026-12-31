import { apiDownload, ApiError, apiRequest } from '@/shared/api/client';
import type {
  MailAccount,
  MailAccountInput,
  MailAttachmentUpload,
  MailConnectionCheck,
  MailMessage,
  MailPage,
  MailQuery,
  MailSendInput,
  MailSendResult
} from '../types/mail.types';

function queryString({ accountId, page, pageSize, keyword }: MailQuery, flaggedOnly = false) {
  const query = new URLSearchParams({ accountId, page: String(page), pageSize: String(pageSize) });
  if (keyword) query.set('keyword', keyword);
  if (flaggedOnly) query.set('flagged', 'true');
  return `?${query}`;
}

export function mailAuthorizationFailed(error: unknown): boolean {
  return error instanceof ApiError && (error.code === 'MAIL_AUTH_EXPIRED' || error.code === 'MAIL_AUTH_FAILED');
}

function mailNotImplemented(error: unknown): boolean {
  return error instanceof ApiError && (error.status === 501 || error.code === 'MAIL_NOT_IMPLEMENTED');
}

export function mailAccountsUnavailable(error: unknown): boolean {
  return mailNotImplemented(error) || (error instanceof ApiError && [404, 405].includes(error.status));
}

export function mailFlagError(error: unknown): string {
  return mailAccountsUnavailable(error) ? '重点邮件标记接口尚未接入后端。' : mailError(error, '更新重点邮件标记失败。');
}

export function mailError(error: unknown, fallback: string): string {
  if (mailAuthorizationFailed(error)) {
    return '邮箱授权失效或被服务商拒绝，请更新邮箱认证凭证。';
  }
  if (mailNotImplemented(error)) {
    return '邮件接口尚未接入后端。';
  }
  return error instanceof Error ? error.message : fallback;
}

function accountOptions(method: 'POST' | 'PUT', payload: MailAccountInput & { id?: string }): RequestInit {
  return { method, body: JSON.stringify(payload), redirect: 'error' };
}

export const mailApi = {
  listAccounts(): Promise<MailAccount[]> {
    return apiRequest<MailAccount[]>('/mail/accounts');
  },

  createAccount(payload: MailAccountInput): Promise<MailAccount> {
    return apiRequest<MailAccount>('/mail/accounts', accountOptions('POST', payload));
  },

  updateAccount(id: string, payload: MailAccountInput): Promise<MailAccount> {
    return apiRequest<MailAccount>(`/mail/accounts/${encodeURIComponent(id)}`, accountOptions('PUT', payload));
  },

  deleteAccount(id: string): Promise<void> {
    return apiRequest<void>(`/mail/accounts/${encodeURIComponent(id)}`, { method: 'DELETE' });
  },

  testAccount(payload: MailAccountInput & { id?: string }): Promise<MailConnectionCheck> {
    return apiRequest<MailConnectionCheck>('/mail/accounts/test', { ...accountOptions('POST', payload), signal: AbortSignal.timeout(45000) });
  },

  syncAccount(id: string): Promise<void> {
    return apiRequest<void>(`/mail/accounts/${encodeURIComponent(id)}/sync`, { method: 'POST', signal: AbortSignal.timeout(60000) });
  },

  listMessages(options: MailQuery, flaggedOnly = false): Promise<MailPage> {
    return apiRequest<MailPage>(`/mail/messages${queryString(options, flaggedOnly)}`);
  },

  getMessage(id: string): Promise<MailMessage> {
    return apiRequest<MailMessage>(`/mail/messages/${encodeURIComponent(id)}`);
  },

  markAsRead(id: string): Promise<void> {
    return apiRequest<void>(`/mail/messages/${encodeURIComponent(id)}/read`, { method: 'PATCH' });
  },

  setFlag(id: string, flagged: boolean): Promise<void> {
    return apiRequest<void>(`/mail/messages/${encodeURIComponent(id)}/flag`, { method: 'PATCH', body: JSON.stringify({ flagged }) });
  },

  listSent(options: MailQuery): Promise<MailPage> {
    return apiRequest<MailPage>(`/mail/sent${queryString(options)}`);
  },

  send(payload: MailSendInput): Promise<MailSendResult> {
    return apiRequest<MailSendResult>('/mail/send', { method: 'POST', body: JSON.stringify(payload) });
  },

  uploadAttachment(file: File): Promise<MailAttachmentUpload> {
    const body = new FormData();
    body.append('file', file);
    return apiRequest<MailAttachmentUpload>('/mail/attachments', { method: 'POST', body });
  },

  downloadAttachment(id: string): Promise<Blob> {
    return apiDownload(`/mail/attachments/${encodeURIComponent(id)}/download`);
  }
};
