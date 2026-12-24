export type ApiProtocol = 'openai-chat-completions' | 'openai-responses' | 'anthropic-messages' | 'google-gemini';
export type ModelType = 'chat' | 'vision' | 'embedding' | 'rerank' | 'asr' | 'ocr' | 'tts';
export type ModelCapability = 'text' | 'vision' | 'audio' | 'file' | 'streaming' | 'tool-calling' | 'structured-output' | 'reasoning' | 'embedding' | 'rerank' | 'asr' | 'ocr' | 'tts';

export interface ProviderPreset {
  id: string;
  name: string;
  group: 'international' | 'domestic' | 'local' | 'custom';
  aliases: string[];
  logo: string;
  protocol: ApiProtocol;
  baseUrl: string;
  website: string;
  docs: string;
  description: string;
  supportsDiscovery: boolean;
}

export interface ModelProvider {
  id: string;
  presetId?: string;
  name: string;
  logo: string;
  protocol: ApiProtocol;
  baseUrl: string;
  apiKeyConfigured: boolean;
  maskedApiKey?: string;
  enabled: boolean;
  custom: boolean;
  timeoutMs: number;
  createdAt: string;
  updatedAt: string;
}

export interface ModelConfig {
  id: string;
  providerId: string;
  modelId: string;
  displayName: string;
  types: ModelType[];
  capabilities: ModelCapability[];
  contextWindow?: number;
  maxOutputTokens?: number;
  temperature?: number;
  topP?: number;
  enabled: boolean;
  isDefault?: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface ProviderConnectionResult {
  success: boolean;
  message: string;
  testedAt: string;
  testType: 'authentication' | 'discovery' | 'inference';
  httpStatus?: number;
  latencyMs?: number;
  errorType?: string;
  modelName?: string;
}
