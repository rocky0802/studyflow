import { apiRequest } from '@/shared/api/client';

export interface ServerConversation { id: string; title: string; modelConfigId?: string; systemPrompt?: string; pinned: boolean; activeJobId?: string; createdAt: string; updatedAt: string }
export interface ServerMessage { id: string; role: 'user' | 'assistant' | 'system' | 'tool'; content: string; reasoningContent?: string; modelName?: string; status: 'pending' | 'generating' | 'completed' | 'stopped' | 'failed'; errorMessage?: string }
export interface Page<T> { items: T[]; total: number; page: number; pageSize: number }
export interface StreamEvent { taskId?: string; conversationId?: string; userMessageId?: string; messageId?: string; content?: string; status?: string; message?: string }
const request = <T>(path: string, method = 'GET', body?: unknown, token?: string) => apiRequest<T>(`/chat${path}`, { method, ...(body === undefined ? {} : { body: JSON.stringify(body) }) }, token);
export const chatApi = {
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
    const value = await response.json().catch(() => ({})) as { message?: string };
    throw new Error(value.message || `聊天请求失败（${response.status}）`);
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
