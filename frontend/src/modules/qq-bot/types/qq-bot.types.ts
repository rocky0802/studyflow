export type BotProtocol = 'qq-official' | 'onebot11';
export type BotStatus = 'unconfigured' | 'stopped' | 'connecting' | 'running' | 'reconnecting' | 'error';
export type BotCapabilityKey = 'chat' | 'knowledge' | 'summary' | 'quiz' | 'plan' | 'reminder' | 'ocr' | 'notes';
export interface QQBot {
  id: string;
  name: string;
  description?: string;
  avatar?: string;
  protocol: BotProtocol;
  status: BotStatus;
  modelId?: string;
  knowledgeBaseIds: string[];
  capabilities: BotCapabilityKey[];
  privateChatEnabled: boolean;
  groupChatEnabled: boolean;
  mentionRequired: boolean;
  startedAt?: string;
  lastHeartbeatAt?: string;
  createdAt: string;
  updatedAt: string;
}

export interface BotStatistics {
  totalBots: number;
  onlineBots: number;
  todayMessages: number;
  averageResponseMs: number | null;
}

export interface BotMessage {
  id: string;
  botId: string;
  direction: 'incoming' | 'outgoing';
  source: 'private' | 'group';
  senderDisplayName: string;
  content: string;
  status: 'pending' | 'success' | 'failed';
  responseTimeMs?: number;
  createdAt: string;
}

export interface BotLog {
  id: string;
  botId: string;
  level: 'DEBUG' | 'INFO' | 'WARN' | 'ERROR';
  category: string;
  message: string;
  createdAt: string;
}

export interface BotCreatePayload {
  name: string;
  description: string;
  protocol: BotProtocol;
  appId?: string;
  appSecret?: string;
  environment?: 'sandbox' | 'production';
  connectionType?: 'http' | 'forward-ws' | 'reverse-ws';
  apiUrl?: string;
  wsUrl?: string;
  accessToken?: string;
  modelId?: string;
  systemPrompt?: string;
  replyLanguage?: string;
  contextMessages?: number;
  maxReplyLength?: number;
  privateChatEnabled?: boolean;
  groupChatEnabled?: boolean;
  mentionRequired?: boolean;
  capabilities?: BotCapabilityKey[];
}
