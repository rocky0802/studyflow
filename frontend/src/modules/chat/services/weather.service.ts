import { storageKeys } from '@/shared/constants/storageKeys';
import type { WeatherSettings } from '@/modules/settings/types/settings.types';

export type WeatherCondition = 'clear' | 'partly-cloudy' | 'cloudy' | 'rain' | 'snow';
export interface CurrentWeather {
  city: string;
  temperature: number;
  condition: WeatherCondition;
  description: string;
  isDay: boolean;
  observedAt: string;
  demo?: boolean;
}
type WeatherQuery = Pick<WeatherSettings, 'city' | 'unit'> & { latitude?: number; longitude?: number };
type WeatherEnvelope = { success?: boolean; data?: CurrentWeather; code?: string | number };
const CACHE_TTL = 20 * 60 * 1000;
const cache = new Map<string, { value: CurrentWeather; expires: number }>();
const pending = new Map<string, Promise<CurrentWeather>>();
const conditions = ['clear', 'partly-cloudy', 'cloudy', 'rain', 'snow'];

function isCurrentWeather(value: unknown): value is CurrentWeather {
  if (!value || typeof value !== 'object') return false;
  const data = value as CurrentWeather;
  const observed = Date.parse(data.observedAt);
  return typeof data.city === 'string' && Boolean(data.city.trim()) && typeof data.temperature === 'number' && Number.isFinite(data.temperature)
    && conditions.includes(data.condition) && typeof data.description === 'string' && typeof data.isDay === 'boolean'
    && Number.isFinite(observed) && Date.now() - observed < 60 * 60 * 1000 && observed - Date.now() < 5 * 60 * 1000
    && (data.demo === undefined || typeof data.demo === 'boolean');
}

// Only this service knows the HTTP contract. Coordinates are transient and never
// written to storage; rounding reduces precision to city level (~10 km).
export async function getCurrentWeather(query: WeatherQuery): Promise<CurrentWeather> {
  if (!query.city.trim() && query.latitude === undefined) throw new Error('请先选择城市');
  const params = new URLSearchParams({ unit: query.unit });
  if (query.latitude !== undefined && query.longitude !== undefined) {
    params.set('latitude', query.latitude.toFixed(1));
    params.set('longitude', query.longitude.toFixed(1));
  } else params.set('city', query.city.trim());
  const key = params.toString();
  const cached = cache.get(key);
  if (cached && cached.expires > Date.now()) return cached.value;
  if (pending.has(key)) return pending.get(key)!;
  const request = (async () => {
    const token = localStorage.getItem(storageKeys.accessToken);
    const response = await fetch(`${(import.meta.env.VITE_API_BASE_URL || '/api').replace(/\/$/, '')}/weather/current?${key}`, {
      headers: token ? { Authorization: `Bearer ${token}` } : {}, signal: AbortSignal.timeout(8000), cache: 'no-store'
    });
    if (!response.ok) throw new Error('天气服务暂不可用');
    const result: WeatherEnvelope = await response.json();
    if (result.success === false || (result.code != null && !['0', '0000', '200'].includes(String(result.code))) || !isCurrentWeather(result.data)) throw new Error('天气数据不可用');
    if (cache.size > 30) cache.clear();
    cache.set(key, { value: result.data, expires: Date.now() + CACHE_TTL });
    return result.data;
  })();
  pending.set(key, request);
  try { return await request; } finally { pending.delete(key); }
}

export function requestWeatherLocation(): Promise<GeolocationCoordinates> {
  return new Promise((resolve, reject) => {
    if (!navigator.geolocation) { reject(new Error('当前浏览器不支持定位，请手动输入城市')); return; }
    navigator.geolocation.getCurrentPosition(position => resolve(position.coords), () => reject(new Error('未获得定位，请手动输入城市')), { enableHighAccuracy: false, timeout: 10_000, maximumAge: 20 * 60 * 1000 });
  });
}
