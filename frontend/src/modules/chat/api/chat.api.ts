import { apiRequest } from '@/shared/api/client';
import type { KnowledgeMessage } from '@/modules/knowledge/types/knowledge.types';
export interface WebSource { title:string; domain:string; url:string; snippet?:string; publishedAt?:string }
export type AgentMode='normal'|'auto'|'agent';
export interface MailGrantInput { accountId:string; recipient:string; intervalMinutes:number; hours:number }
export interface MailGrantView { accounts:{id:string;address:string}[]; grant:(Omit<MailGrantInput,'hours'> & {sender:string;expiresAt:string})|null }
export const probeLabels:Record<string,string>={SUPPORTED:'支持工具调用',UNSUPPORTED:'未返回工具调用',PROTOCOL_ERROR:'协议不兼容',INVALID_ARGUMENTS:'工具参数解析失败',TIMEOUT:'测试超时',UNTESTED:'尚未测试',UPSTREAM_ERROR:'上游请求失败'};
export interface AgentCard {
  [key:string]:unknown;
  timezone?:string;
  citations?:{id:string;documentId:string;documentName:string;chunkIndex:number;pageNumber?:number}[];
}
export interface AgentStep {
  taskId:string; messageId:string; taskStatus:string; step:number; tool:string; status:string;
  summary?:string; resourceId?:string; startedAt:string; endedAt?:string; card?:AgentCard|null;
  confirmation?:{id:string;expiresAt:string;preview:Record<string,unknown>};
}
export interface ChatOptions { agentMode?:AgentMode; reasoningEffort?:string; webSearch?:boolean; temperature?:number; topP?:number; contextWindow?:number; maxTokens?:number }
export interface ReasoningInfo {
  requestModelId?:string|null;requestProtocol?:string|null;reasoningParameters?:string|null;firstTextMs?:number|null;elapsedMs?:number|null;
  reasoningEffort?:string|null; reasoningTokens?:number|null
  promptTokens?:number|null; completionTokens?:number|null; totalTokens?:number|null
}
export type OptimizerStyle = 'SMART'|'CONCISE'|'DETAILED';
export type OptimizeMode = 'TEXT'|'IMAGE'|'EDIT';
export interface OptimizedPrompt { originalPrompt:string; optimizedPrompt:string; modelName:string; durationMs:number }
export interface ChatToolConfig {
  optimizerModelId:string|null; optimizerStyle:OptimizerStyle; searchProvider:'tavily'|'searxng'; baseUrl:string;
  hasKey:boolean; enabled:boolean; resultCount:number; timeoutMs:number; searchDepth:'basic'|'advanced';
  language:string; safeSearch:number; timeRange:'all'|'day'|'week'|'month'|'year'; degradeOnFailure:boolean;
  providerDefaults:Record<string,string>;
}
export interface SearchConnectionResult { success:boolean; provider:string; httpStatus?:number; durationMs:number; resultCount:number; errorCode?:string; message?:string }

export interface ServerConversation { id: string; title: string; modelConfigId?: string; systemPrompt?: string; pinned: boolean; activeJobId?: string; createdAt: string; updatedAt: string }
export interface ServerMessage extends KnowledgeMessage, ReasoningInfo { id: string; role: 'user' | 'assistant' | 'system' | 'tool'; content: string; reasoningContent?: string; modelName?: string; promptTokens?: number | null; completionTokens?: number | null; totalTokens?: number | null; status: 'pending' | 'generating' | 'completed' | 'stopped' | 'failed'; errorMessage?: string; messageType?: 'TEXT'|'IMAGE'|'FILE'|'ERROR'; imageTaskId?: string; attachments?:import('./attachments.api').Attachment[]; webSources?:WebSource[]; webSearchNotice?:string }
export interface Page<T> { items: T[]; total: number; page: number; pageSize: number }
export interface StreamEvent extends KnowledgeMessage, ReasoningInfo { attachments?:import('./attachments.api').Attachment[]; modelName?:string; modelConfigId?:string; traceId?:string; sequence?:number; taskId?: string; conversationId?: string; userMessageId?: string; messageId?: string; learningProfileApplied?: boolean; memoryNotice?:string; content?: string; status?: string; message?: string; webSources?:WebSource[]; phase?:string; resultCount?:number }
const request = <T>(path: string, method = 'GET', body?: unknown, token?: string) => apiRequest<T>(`/chat${path}`, { method, ...(body === undefined ? {} : { body: JSON.stringify(body) }) }, token);
export const chatApi = {
  probes:()=>request<Record<string,string>>('/agent/probes'),
  probe:(id:string)=>request<{status:string;traceId?:string}>(`/agent/probes/${encodeURIComponent(id)}`,'POST'),
  mailGrant:()=>request<MailGrantView>('/agent/mail-grant'),
  grant:(input:MailGrantInput)=>request<MailGrantView>('/agent/mail-grant','PUT',input),
  revoke:()=>request<MailGrantView>('/agent/mail-grant','DELETE'),
  steps:(conversation:string)=>request<AgentStep[]>(`/agent/${conversation}/steps`),
  decide:(task:string,id:string,approve:boolean)=>request<boolean>(`/agent/${task}/confirm/${id}`,'POST',{approve}),
  tools:()=>request<ChatToolConfig>('/tools'),
  optimize:(prompt:string,mode:OptimizeMode,modelId?:string,signal:AbortSignal=AbortSignal.timeout(35000))=>apiRequest<OptimizedPrompt>('/chat/prompt/optimize',{method:'POST',signal,body:JSON.stringify({prompt,mode,modelId})}),
  saveOptimizer:(body:Pick<ChatToolConfig,'optimizerModelId'|'optimizerStyle'>)=>request<ChatToolConfig>('/tools/optimizer','PUT',body),
  saveSearch:(body:object)=>apiRequest<ChatToolConfig>('/chat/tools/search',{method:'PUT',redirect:'error',body:JSON.stringify(body)}),
  testSearch:(body:object)=>apiRequest<SearchConnectionResult>('/chat/tools/search/test',{method:'POST',redirect:'error',signal:AbortSignal.timeout(25000),body:JSON.stringify(body)}),
  snapshot:(id:string,taskId:string)=>request<{taskId:string;messageId:string;phase:string;content:string;reasoningContent?:string;webSources?:WebSource[];webSearchNotice?:string}>(`/conversations/${id}/generation?taskId=${encodeURIComponent(taskId)}`),
  conversations: (keyword = '', page = 1) => request<Page<ServerConversation>>(`/conversations?${new URLSearchParams({ keyword, page: String(page), pageSize: '100' })}`),
  create: (modelConfigId?: string, token?: string) => request<ServerConversation>('/conversations', 'POST', { modelConfigId }, token),
  get: (id: string) => request<ServerConversation>(`/conversations/${id}`),
  update: (id: string, body: { title?: string; pinned?: boolean; modelConfigId?: string }) => request<ServerConversation>(`/conversations/${id}`, 'PATCH', body),
  remove: (id: string, token?: string) => request<void>(`/conversations/${id}`, 'DELETE', undefined, token),
  messages: (id: string, page = 1) => request<Page<ServerMessage>>(`/conversations/${id}/messages?page=${page}&pageSize=100`),
  stop: (taskId: string, token?: string) => request<void>('/stop', 'POST', { taskId }, token)
};

/** POST SSE through authenticated fetch; TextDecoderStream handles split UTF-8 code points. */
export async function streamChat(path: string, body: unknown, token: string, signal: AbortSignal, event: (name: string, data: StreamEvent) => void) {
  return streamResponse(`/chat${path}`, body, token, signal, event);
}

export async function streamResponse(path: string, body: unknown, token: string, signal: AbortSignal, event: (name: string, data: StreamEvent) => void) {
  const base = (import.meta.env.VITE_API_BASE_URL || '/api').replace(/\/$/, '');
  const response = await fetch(`${base}${path}`, { method: 'POST', signal, headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json', Accept: 'text/event-stream' }, body: JSON.stringify(body) });
  if (!response.ok || !response.body || !response.headers.get('content-type')?.includes('text/event-stream')) {
    const value = await response.json().catch(() => ({})) as { message?: string;traceId?:string };
    const trace=value.traceId || response.headers.get('X-Trace-Id');
    throw new Error((value.message || `聊天请求失败（${response.status}）`)+(trace?` (Trace ID: ${trace})`:''));
  }
  const reader = response.body.pipeThrough(new TextDecoderStream()).getReader();
  let buffer = '', terminal = false;
  let trailingCR = false;
  try {
    while (true) {
      const part = await reader.read();
      if (part.done) break;
      let chunkText: string = (trailingCR ? '\r' : '') + part.value;
      trailingCR = chunkText.endsWith('\r');
      if (trailingCR) chunkText = chunkText.slice(0, -1);
      buffer += chunkText.replace(/\r\n/g, '\n').replace(/\r/g, '\n');
      let boundary: number;
      while ((boundary = buffer.indexOf('\n\n')) !== -1) {
        const frame = buffer.slice(0, boundary); buffer = buffer.slice(boundary + 2);
        let name = 'message'; const data: string[] = [];
        for (const line of frame.split('\n')) { if (line.startsWith('event:')) name = line.slice(6).trim(); if (line.startsWith('data:')) data.push(line.slice(5).replace(/^ /, '')); }
        if (!data.length) continue;
        const value: unknown = JSON.parse(data.join('\n'));
        if (!value || typeof value !== 'object') throw new Error('聊天服务返回无效事件');
        event(name, value as StreamEvent);
        if (['done', 'stopped', 'error'].includes(name)) terminal = true;
      }
      if (buffer.length > 2_000_000) throw new Error('聊天事件超过长度限制');
    }
    if (!terminal) throw new Error('生成连接已中断，请刷新查看已保存的回复。');
  } finally { await reader.cancel().catch(() => {}); reader.releaseLock(); }
}
