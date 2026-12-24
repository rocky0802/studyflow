// Memory-only, short-lived draft; never persist private OCR text to localStorage.
let pending: { key: string; token: string; content: string; conversationId?: string; expires: number } | undefined;
export function prepareOcrChat(content: string, conversationId?: string) {
  const key = crypto.randomUUID(); pending = { key, content, conversationId, token: localStorage.getItem('token') || '', expires: Date.now() + 60_000 }; return key;
}
export function consumeOcrChat(key: unknown) {
  const value = pending; pending = undefined;
  if (!value || key !== value.key || value.expires < Date.now() || value.token !== localStorage.getItem('token')) return undefined;
  return { content: value.content, conversationId: value.conversationId };
}
