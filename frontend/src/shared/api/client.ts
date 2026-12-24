import { storageKeys } from '@/shared/constants/storageKeys';

const baseUrl = (import.meta.env.VITE_API_BASE_URL || '/api').replace(/\/$/, '');

export class ApiError extends Error {
  constructor(message: string, public readonly status: number) { super(message); this.name = 'ApiError'; }
}

/** Shared JSON transport. Paths are relative to VITE_API_BASE_URL (already includes /api). */
export async function apiRequest<T>(path: string, options: RequestInit = {}, token = localStorage.getItem(storageKeys.accessToken)): Promise<T> {
  let response: Response;
  const isBinaryBody = typeof Blob !== 'undefined' && options.body instanceof Blob;
  try {
    response = await fetch(`${baseUrl}${path}`, {
      ...options,
      signal: options.signal ?? AbortSignal.timeout(15000),
      headers: { Accept: 'application/json', ...(options.body && !(options.body instanceof FormData) && !isBinaryBody ? { 'Content-Type': 'application/json' } : {}), ...(token ? { Authorization: `Bearer ${token}` } : {}), ...options.headers }
    });
  } catch {
    throw new Error('无法连接后端服务或请求超时，请稍后重试。');
  }
  if (response.status === 204) return undefined as T;
  const body: unknown = await response.json().catch(() => null);
  const envelope = body && typeof body === 'object' ? body as { code?: string | number; success?: boolean; message?: string; msg?: string; data?: T } : undefined;
  const failedCode = envelope?.code != null && !['0000', '0', '200'].includes(String(envelope.code));
  if (!response.ok || envelope?.success === false || failedCode) {
    throw new ApiError(response.status === 401 ? '登录已过期，请重新登录。' : response.status === 403 ? '当前账号没有执行此操作的权限。' : envelope?.message || envelope?.msg || `服务请求失败（${response.status}），请重试。`, response.status);
  }
  if (body == null) throw new Error('后端服务返回了无效的数据。');
  return envelope && 'data' in envelope ? envelope.data as T : body as T;
}
