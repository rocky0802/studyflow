import { ApiError } from '@/shared/api/client';
import { storageKeys } from '@/shared/constants/storageKeys';
import { locationApi } from '../api/location.api';
import type { UserLocation } from '../types/location.types';

const POSITION_TIMEOUT_MS = 12_000;
const PERMISSION_GRACE_MS = 20_000;
const POSITION_MAX_AGE_MS = 5 * 60_000;
let positionRequest: Promise<GeolocationCoordinates> | null = null;
let cityRequest: { token: string; promise: Promise<UserLocation> } | null = null;

export class GeolocationFailure extends Error {
  constructor(message: string, public readonly code: string) {
    super(message);
    this.name = 'GeolocationFailure';
  }
}

declare const window: Window | undefined;

export function geolocationSupported(): boolean {
  return typeof navigator !== 'undefined' && typeof navigator.geolocation?.getCurrentPosition === 'function';
}

export function secureGeolocationContext(): boolean {
  const target = typeof window !== 'undefined' ? window : typeof globalThis.location !== 'undefined' ? globalThis : undefined;
  if (!target) return true;
  const secure = (target as { isSecureContext?: boolean }).isSecureContext;
  if (secure === true) return true;
  if (secure === false) return false;
  const location = target.location;
  if (location?.protocol === 'https:') return true;
  return ['localhost', '127.0.0.1', '::1', '[::1]'].includes(location?.hostname || '');
}

function deniedMessage(error: GeolocationPositionError): string {
  const detail = String(error.message || '').toLowerCase();
  if (detail.includes('disabled') || detail.includes('blocked')) {
    return '浏览器定位权限已被禁用，请在浏览器设置中允许后重试，或手动输入城市';
  }
  return '您已拒绝定位权限，请允许后重试，或手动输入城市';
}

async function geolocationPermissionState(): Promise<PermissionState | 'unsupported'> {
  if (typeof navigator === 'undefined' || !navigator.permissions?.query) return 'unsupported';
  try {
    return (await navigator.permissions.query({ name: 'geolocation' as PermissionName })).state;
  } catch {
    return 'unsupported';
  }
}

export async function requestCurrentPosition(): Promise<GeolocationCoordinates> {
  if (!secureGeolocationContext()) {
    throw new GeolocationFailure('当前页面不支持安全定位，请使用 HTTPS 或 localhost 访问', 'INSECURE_CONTEXT');
  }
  if (!geolocationSupported()) {
    throw new GeolocationFailure('当前浏览器不支持定位，请手动输入城市', 'UNSUPPORTED');
  }
  if (positionRequest) return positionRequest;
  // The browser's native timeout excludes time spent waiting for permission.
  let expired = false;
  let deadline: ReturnType<typeof setTimeout>;
  positionRequest = new Promise<GeolocationCoordinates>((resolve, reject) => {
    deadline = setTimeout(() => {
      expired = true;
      reject(new GeolocationFailure('定位请求超时，请确认定位权限或手动输入城市', 'TIMEOUT'));
    }, POSITION_TIMEOUT_MS + PERMISSION_GRACE_MS);
    void (async () => {
      const permission = await geolocationPermissionState();
      if (expired) return;
      if (permission === 'denied') {
        reject(new GeolocationFailure(
          '浏览器定位权限已被禁用，请在浏览器设置中允许后重试，或手动输入城市',
          'PERMISSION_BLOCKED'
        ));
        return;
      }
      try {
        navigator.geolocation.getCurrentPosition(
          position => resolve(position.coords),
          error => {
            if (error.code === 1) reject(new GeolocationFailure(deniedMessage(error), 'PERMISSION_DENIED'));
            else if (error.code === 2) reject(new GeolocationFailure('无法获取当前位置，请稍后重试或手动输入城市', 'POSITION_UNAVAILABLE'));
            else if (error.code === 3) reject(new GeolocationFailure('定位请求超时，请检查网络或手动输入城市', 'TIMEOUT'));
            else reject(new GeolocationFailure('无法获取当前位置，请稍后重试或手动输入城市', 'POSITION_UNAVAILABLE'));
          },
          {
            enableHighAccuracy: false,
            timeout: POSITION_TIMEOUT_MS,
            maximumAge: POSITION_MAX_AGE_MS
          }
        );
      } catch {
        reject(new GeolocationFailure('无法获取当前位置，请稍后重试或手动输入城市', 'POSITION_UNAVAILABLE'));
      }
    })();
  }).finally(() => {
    clearTimeout(deadline);
    positionRequest = null;
  });
  return positionRequest;
}

function reverseError(error: unknown): Error {
  if (error instanceof ApiError) {
    const messages: Record<string, string> = {
      MAP_NOT_CONFIGURED: '地图服务尚未配置，请先填写高德 Web 服务 Key，或手动输入城市',
      MAP_CONFIGURATION_ERROR: '地图服务凭证或权限配置错误，请检查高德 Web 服务 Key 或联系管理员',
      GEOCODING_UPSTREAM_ERROR: '逆地理编码服务异常，请稍后重试或手动输入城市',
      MAP_TIMEOUT: '逆地理编码服务超时，请稍后重试或手动输入城市',
      MAP_RATE_LIMITED: error.message || '地图服务请求过于频繁，请稍后重试',
      MAP_UNAVAILABLE: '网络连接失败，无法完成城市识别，请检查网络或手动输入城市'
    };
    const mapped = error.code ? messages[error.code] : undefined;
    if (mapped) return new GeolocationFailure(mapped, error.code || 'MAP_ERROR');
    return error;
  }
  if (error instanceof Error) {
    if (/网络连接失败|无法连接后端/.test(error.message)) {
      return new GeolocationFailure('网络连接失败，无法完成城市识别，请检查网络或手动输入城市', 'NETWORK');
    }
    if (/请求超时/.test(error.message)) {
      return new GeolocationFailure('定位网络请求超时，无法完成城市识别，请检查网络或手动输入城市', 'NETWORK_TIMEOUT');
    }
    return error;
  }
  return new GeolocationFailure('逆地理编码服务异常，请稍后重试或手动输入城市', 'MAP_ERROR');
}

export function locateCurrentCity(): Promise<UserLocation> {
  const token = localStorage.getItem(storageKeys.accessToken);
  if (!token) return Promise.reject(new Error('请登录后再使用定位'));
  if (cityRequest) {
    if (cityRequest.token === token) return cityRequest.promise;
    return Promise.reject(new Error('上次定位尚未结束，请稍后重新定位'));
  }
  const promise = (async () => {
    const coordinates = await requestCurrentPosition();
    if (!Number.isFinite(coordinates.latitude) || !Number.isFinite(coordinates.longitude)
        || Math.abs(coordinates.latitude) > 90 || Math.abs(coordinates.longitude) > 180) {
      throw new GeolocationFailure('无法获取当前位置，请稍后重试或手动输入城市', 'INVALID_COORDINATES');
    }
    if (token !== localStorage.getItem(storageKeys.accessToken)) throw new Error('登录状态已更改，请重新定位');
    try {
      const location = await locationApi.reverseGeocodeAndSave(
        Number(coordinates.latitude.toFixed(7)), Number(coordinates.longitude.toFixed(7)), token
      );
      if (!location?.city?.trim()) {
        throw new GeolocationFailure('逆地理编码服务异常，请稍后重试或手动输入城市', 'INVALID_LOCATION');
      }
      return location;
    } catch (error) {
      throw reverseError(error);
    }
  })().finally(() => {
    cityRequest = null;
  });
  cityRequest = { token, promise };
  return promise;
}
