export type MailProvider = 'qq' | '163' | '126' | 'gmail' | 'outlook' | 'custom';
export type MailEncryption = 'ssl' | 'starttls';
export type MailConnectionStatus = 'connected' | 'failed' | 'unknown' | 'testing' | 'auth_expired';
export type MailFolder = 'inbox' | 'sent';
export type MailFolderView = MailFolder | 'flagged';

export const mailConnectionLabels: Record<MailConnectionStatus, string> = {
  connected: '已连接', failed: '连接失败', unknown: '待测试', testing: '测试中', auth_expired: '授权失效'
};

export const mailSendLabels = { sent: '已发送', failed: '发送失败', pending: '待确认' } as const;

export interface MailAccount {
  id: string;
  provider: MailProvider;
  emailAddress: string;
  displayName: string;
  username: string;
  imapHost: string;
  imapPort: number;
  imapEncryption: MailEncryption;
  smtpHost: string;
  smtpPort: number;
  smtpEncryption: MailEncryption;
  connectionStatus: MailConnectionStatus;
  lastError?: string;
  lastConnectedAt?: string;
  isDefault?: boolean;
}

export interface MailAccountInput {
  provider: MailProvider;
  emailAddress: string;
  displayName: string;
  username: string;
  credential?: string;
  imapHost: string;
  imapPort: number;
  imapEncryption: MailEncryption;
  smtpHost: string;
  smtpPort: number;
  smtpEncryption: MailEncryption;
}

export interface MailConnectionCheck {
  imap: { success: boolean; message: string; latencyMs?: number };
  smtp: { success: boolean; message: string; latencyMs?: number };
}

export interface MailAttachment {
  id: string;
  fileName: string;
  contentType?: string;
  size: number;
}

export interface MailMessage {
  id: string;
  accountId: string;
  folder: MailFolder;
  fromName?: string;
  fromEmail?: string;
  to: string[];
  cc: string[];
  subject: string;
  textBody?: string;
  htmlBody?: string;
  preview?: string;
  receivedAt?: string;
  sentAt?: string;
  unread: boolean;
  flagged?: boolean;
  hasAttachments: boolean;
  attachments: MailAttachment[];
  sendStatus?: MailSendResult['sendStatus'];
  errorMessage?: string;
}

export interface MailPage {
  items: MailMessage[];
  page: number;
  pageSize: number;
  total: number;
  hasNext: boolean;
}

export interface MailSendInput {
  accountId: string;
  to: string[];
  cc: string[];
  subject: string;
  textBody: string;
  attachmentIds: string[];
}

export interface MailSendResult {
  sendStatus: keyof typeof mailSendLabels;
  errorMessage?: string;
}

export interface MailQuery {
  accountId: string;
  page: number;
  pageSize: number;
  keyword?: string;
}

export interface MailAttachmentUpload {
  id: string;
  fileName: string;
  size: number;
  contentType?: string;
}
