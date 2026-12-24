import type { ApiProtocol } from '../types/provider.types';

export function normalizeBaseUrl(value: string) {
  return value.trim().replace(/\/+$/, '');
}

export function requestUrl(baseUrl: string, protocol: ApiProtocol) {
  const base = normalizeBaseUrl(baseUrl);
  if (!base) return '';
  if (!isValidBaseUrl(base)) return '';
  const compatible = base.replace(/\/(chat\/completions|responses|models)$/, '');
  const versioned = new URL(compatible).pathname.replace(/\/$/, '') ? compatible : `${compatible}/v1`;
  if (protocol === 'openai-responses') return `${versioned}/responses`;
  if (protocol === 'anthropic-messages') return `${base}/v1/messages`;
  if (protocol === 'google-gemini') return `${base}/v1beta/models/{model}:generateContent`;
  return `${versioned}/chat/completions`;
}

export function isValidBaseUrl(value: string) {
  if (!value.trim()) return true;
  try { return ['http:', 'https:'].includes(new URL(value).protocol); } catch { return false; }
}
