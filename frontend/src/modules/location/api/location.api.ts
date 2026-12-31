import { apiRequest, apiUsesHttps } from '@/shared/api/client';
import type { LocationDraft, UserLocation } from '../types/location.types';

function browserTimezone(): string | undefined {
  try {
    return Intl.DateTimeFormat().resolvedOptions().timeZone;
  } catch {
    return undefined;
  }
}

export type AmapKeyStatus = { personalConfigured: boolean; systemConfigured: boolean };

export function canSubmitAmapKey() {
  const api = new URL(import.meta.env.VITE_API_BASE_URL || '/api', window.location.origin);
  const loopback = ['localhost', '127.0.0.1', '[::1]'];
  return apiUsesHttps() || (loopback.includes(window.location.hostname) && loopback.includes(api.hostname)
    && ['http:', 'https:'].includes(api.protocol));
}

export const locationApi = {
  amapKeyStatus: () => apiRequest<AmapKeyStatus>('/location/amap-key', { cache: 'no-store' }),
  async saveAmapKey(key: string) {
    if (!canSubmitAmapKey()) throw new Error('请通过 HTTPS 或本机 localhost 配置高德 Key');
    if (!/^[A-Za-z0-9_-]{16,128}$/.test(key.trim())) throw new Error('请填写完整的高德 Web 服务 Key');
    return apiRequest<AmapKeyStatus>('/location/amap-key', {
      method: 'PUT', body: JSON.stringify({ key: key.trim() }), redirect: 'error', cache: 'no-store'
    });
  },
  removeAmapKey: () => apiRequest<AmapKeyStatus>('/location/amap-key', { method: 'DELETE', redirect: 'error' }),
  current: () => apiRequest<LocationDraft>('/location/current', { cache: 'no-store' }),
  saveManual: (city: string) => apiRequest<UserLocation>('/location/manual', { method: 'POST', body: JSON.stringify({ city }) }),
  reverseGeocodeAndSave(latitude: number, longitude: number, token: string) {
    const timezone = browserTimezone();
    return apiRequest<UserLocation>('/location/reverse-geocode/save', {
      method: 'POST', headers: timezone ? { 'X-Timezone': timezone } : {},
      body: JSON.stringify({ latitude, longitude }), signal: AbortSignal.timeout(22_000), redirect: 'error'
    }, token);
  }
};
