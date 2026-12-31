export type ApiProtocol = 'openai-chat-completions' | 'openai-responses' | 'anthropic-messages' | 'google-gemini';
export type ModelType = 'chat' | 'image' | 'vision' | 'embedding' | 'rerank' | 'asr' | 'ocr' | 'tts' | 'video' | 'unknown';
export type Operation = 'chat' | 'generate' | 'edit' | 'vision' | 'embedding' | 'rerank' | 'asr';
export type ImageParameters = Record<string, string | number>;
export interface ModelRouting {
  reasoningEfforts?:string[];
  defaultEffort?:string;
  reasoningSummary?:boolean;
  reasoningParameter?:'CHAT_REASONING_EFFORT'|'RESPONSES_REASONING_EFFORT'|'DEEPSEEK_THINKING';
  supportedProtocols: string[]; defaultProtocol: string | null; capabilities: string[];
  endpointOverride?: string; requestTimeout?: number; maxReferences?: number;
  defaultParameters: ImageParameters; inputModalities?: string[]; outputModalities?: string[];
}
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
  requestSettings?: ProviderRequestSettings;
  defaultHeaders?: Record<string,string>;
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

export interface ProviderRequestSettings {
  testTimeoutMs: number; testMaxRetries: number; testTotalTimeoutMs: number;
  textFirstTokenTimeoutMs: number; reasoningFirstTokenTimeoutMs: number; streamIdleTimeoutMs: number;
  textTotalTimeoutMs: number; imageTotalTimeoutMs: number; generationMaxRetries: number;
  retryInitialDelayMs: number; retryMaxDelayMs: number;
}

export interface ReasoningReport {
  model:string; protocol:string; mapping:string; startedAt:number; elapsedMs:number;
  status:'RUNNING'|'COMPLETED'|'CANCELLED'|'FAILED'; current?:string|null; retries:number; error?:string|null;
  steps:Array<{
    effort?:string|null; stream:boolean; parameters:Record<string,unknown>; httpStatus?:number|null;
    firstTextMs?:number|null; elapsedMs:number; retries:number; result:'EVIDENCE'|'ACCEPTED'|'REJECTED'|'FAILED'; error?:string|null;
    summaryObserved?:boolean;usage?:{promptTokens?:number|null;completionTokens?:number|null;reasoningTokens?:number|null}|null;
  }>;
}
export interface ModelConfig {
  availableEfforts?:string[];
  effortsRejected?:boolean;
  probeStatus?:ReasoningReport['status'];
  probeStartedAt?:number;
  routing?: ModelRouting;
  testStatus?: string;
  lastTestAt?: string;
  lastTestError?: string;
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
  defaultImage?: boolean;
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
