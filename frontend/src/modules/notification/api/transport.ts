import { apiRequest, baseUrl } from '@/shared/api/client';

export function allowedOrigin(url: URL) {
  if (url.protocol === 'https:') return true;
  if (url.protocol !== 'http:') return false;
  if (['localhost','[::1]'].includes(url.hostname)) return true;
  if (!/^\d+\.\d+\.\d+\.\d+$/.test(url.hostname)) return false;
  return /^(?:127|10|192\.168|172\.(?:1[6-9]|2\d|3[01]))\./.test(url.hostname);
}

export function checkTransport() {
  if (typeof window === 'undefined') return;
  const page=new URL(window.location.href), api=new URL(baseUrl,page);
  if (!allowedOrigin(page)||!allowedOrigin(api)||(page.protocol==='https:'&&api.protocol!=='https:')) {
    throw new Error('公网通知服务需要 HTTPS 连接。');
  }
}

export async function notificationRequest<T>(path:string, options:RequestInit={}, token?:string) {
  checkTransport();
  return apiRequest<T>(path,{...options,redirect:'error',cache:'no-store'},token);
}
