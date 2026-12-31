import { protocols } from './routing';

export function normalizeBaseUrl(value: string) {
  return value.trim().replace(/\/+$/, '');
}

export function requestUrl(baseUrl: string, protocol: string, override?: string) {
  const base = normalizeBaseUrl(baseUrl);
  if (!base) return '';
  if (!isValidBaseUrl(base)) return '';
  const compatible = base.replace(/\/(chat\/completions|responses|models|images\/(generations|edits)|embeddings|audio\/(transcriptions|speech)|messages|rerank)$/, '').replace(/(?:\/v1){2,}$/, '/v1');
  const versioned = new URL(compatible).pathname.replace(/\/$/, '') ? compatible : `${compatible}/v1`;
  const path = override?.replace(/^\//,'') || protocols[protocol.toUpperCase().replaceAll('-', '_')];
  if (!path || !/^[\w-]+(?:\/[\w-]+)*$/.test(path)) return '';
  return `${versioned}/${path.replace(/^(?:v1\/)+/,versioned.endsWith('/v1') ? '' : 'v1/')}`;
}

export function isValidBaseUrl(value: string) {
  if (!value.trim()) return true;
  try { return ['http:', 'https:'].includes(new URL(value).protocol); } catch { return false; }
}
