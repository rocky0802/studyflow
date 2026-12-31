import { storageKeys } from '@/shared/constants/storageKeys';

export const baseUrl = (import.meta.env.VITE_API_BASE_URL || '/api').replace(/\/$/, '');

export class ApiError extends Error {
  constructor(message: string, public readonly status: number, public readonly code?: string) {
    super(message);
    this.name = 'ApiError';
  }
}

async function request(path: string, options: RequestInit, token: string | null, accept: string): Promise<Response> {
  try {
    return await fetch(`${baseUrl}${path}`, {
      ...options,
      signal: options.signal ?? AbortSignal.timeout(15000),
      headers: { Accept: accept, ...(options.body && !(options.body instanceof FormData) ? { 'Content-Type': 'application/json' } : {}), ...(token ? { Authorization: `Bearer ${token}` } : {}), ...options.headers }
    });
  } catch (error) {
    if (error instanceof DOMException && error.name === 'TimeoutError') {
      throw new Error('请求超时，请稍后重试。');
    }
    throw new Error('无法连接后端，请检查网络连接后重试。');
  }
}

export function apiUsesHttps(): boolean {
  return window.location.protocol === 'https:' && new URL(baseUrl, window.location.origin).protocol === 'https:';
}

export async function apiDownload(path: string, signal?:AbortSignal, options: RequestInit = {}): Promise<Blob> {
  const response = await request(path, { ...options, redirect: 'error',signal }, localStorage.getItem(storageKeys.accessToken), 'application/octet-stream, audio/*, application/json;q=0.5');
  if (!response.ok) await readJsonResponse(response);
  return response.blob();
}

/** Shared JSON transport. Paths are relative to VITE_API_BASE_URL (already includes /api). */
export async function apiRequest<T>(path: string, options: RequestInit = {}, token = localStorage.getItem(storageKeys.accessToken)): Promise<T> {
  return readJsonResponse<T>(await request(path, options, token, 'application/json'));
}

async function readJsonResponse<T>(response: Response): Promise<T> {
  if (response.status === 204) return undefined as T;
  const body: unknown = await response.json().catch(() => null);
  return unwrapJson<T>(response.status, body);
}

export function apiUpload<T>(path: string, form: FormData, progress: (percent: number) => void, signal: AbortSignal): Promise<T> {
  return new Promise((resolve, reject) => {
    const xhr = new XMLHttpRequest();
    const abort = () => xhr.abort();
    if (signal.aborted) { reject(new Error('上传已取消。')); return; }
    xhr.open('POST', `${baseUrl}${path}`);
    xhr.responseType = 'json';
    xhr.timeout = 60000;
    xhr.setRequestHeader('Accept', 'application/json');
    const token = localStorage.getItem(storageKeys.accessToken);
    if (token) xhr.setRequestHeader('Authorization', `Bearer ${token}`);
    xhr.upload.onprogress = event => {
      if (event.lengthComputable && event.total > 0) progress(Math.floor(event.loaded / event.total * 100));
    };
    xhr.onload = () => {
      try { resolve(unwrapJson<T>(xhr.status, xhr.response)); }
      catch (error) { reject(error); }
    };
    xhr.onerror = () => reject(new Error('无法连接后端，请检查网络连接后重试。'));
    xhr.ontimeout = () => reject(new Error('上传超时，请稍后重试。'));
    xhr.onabort = () => reject(new Error('上传已取消。'));
    xhr.onloadend = () => signal.removeEventListener('abort', abort);
    signal.addEventListener('abort', abort, { once: true });
    xhr.send(form);
  });
}

function unwrapJson<T>(status: number, body: unknown): T {
  if (status === 204) return undefined as T;
  const envelope = body && typeof body === 'object' ? body as { code?: string | number; success?: boolean; message?: string; msg?: string; data?: T } : undefined;
  const failedCode = envelope?.code != null && !['0000', '0', '200'].includes(String(envelope.code));
  if (status < 200 || status >= 300 || envelope?.success === false || failedCode) {
    const message = status === 401
      ? '登录已过期，请重新登录。'
      : envelope?.message || envelope?.msg || (status === 403
        ? '当前账号没有执行此操作的权限。'
        : `服务请求失败（${status}），请重试。`);
    throw new ApiError(
      message,
      status,
      envelope?.code == null ? undefined : String(envelope.code)
    );
  }
  if (body == null) throw new Error('后端服务返回了无效的数据。');
  return envelope && 'data' in envelope ? envelope.data as T : body as T;
}
