import { storageKeys } from '@/shared/constants/storageKeys';
import { apiRequest } from '@/shared/api/client';
import type { WeatherSettings } from '@/modules/settings/types/settings.types';
import { requestCurrentPosition } from '@/modules/location/services/geolocation.service';

export type WeatherCondition = 'clear' | 'partly-cloudy' | 'cloudy' | 'rain' | 'snow';
export interface CurrentWeather {
  city: string;
  temperature: number;
  condition: WeatherCondition;
  description: string;
  isDay: boolean;
  observedAt: string;
  temperatureMax: number;
  temperatureMin: number;
  unit: 'celsius' | 'fahrenheit';
  updatedAt: string;
  demo?: boolean;
}
type WeatherQuery = Pick<WeatherSettings, 'city' | 'unit'> & Partial<Pick<WeatherSettings, 'countryCode' | 'province' | 'cityCode' | 'locationUpdatedAt'>>;
const CACHE_TTL = 20 * 60 * 1000;
const cache = new Map<string, { value: CurrentWeather; expires: number }>();
const pending = new Map<string, Promise<CurrentWeather>>();
let sessionToken: string | null = null;
const conditions = ['clear', 'partly-cloudy', 'cloudy', 'rain', 'snow'];

function isCurrentWeather(value: unknown): value is CurrentWeather {
  if (!value || typeof value !== 'object') return false;
  const data = value as CurrentWeather;
  const observed = Date.parse(data.observedAt);
  const updated = Date.parse(data.updatedAt);
  return typeof data.city === 'string' && Boolean(data.city.trim()) && typeof data.temperature === 'number' && Number.isFinite(data.temperature)
    && typeof data.temperatureMax === 'number' && Number.isFinite(data.temperatureMax)
    && typeof data.temperatureMin === 'number' && Number.isFinite(data.temperatureMin)
    && conditions.includes(data.condition) && typeof data.description === 'string' && typeof data.isDay === 'boolean'
    && (data.unit === 'celsius' || data.unit === 'fahrenheit')
    && Number.isFinite(observed) && Date.now() - observed < 60 * 60 * 1000 && observed - Date.now() < 5 * 60 * 1000
    && Number.isFinite(updated) && Date.now() - updated < 24 * 60 * 60 * 1000 && updated - Date.now() < 5 * 60 * 1000
    && data.temperatureMin <= data.temperatureMax && data.description.trim().length > 0
    && (data.demo === undefined || data.demo === false);
}

export function weatherKey(query: WeatherQuery): string {
  return JSON.stringify([query.city.trim(), query.unit, query.countryCode, query.province, query.cityCode, query.locationUpdatedAt]);
}

export async function getCurrentWeather(query: WeatherQuery): Promise<CurrentWeather> {
  if (!query.city.trim()) throw new Error('请先选择城市');
  const token = localStorage.getItem(storageKeys.accessToken);
  if (sessionToken !== token) {
    sessionToken = token;
    cache.clear();
    pending.clear();
  }
  if (!token) throw new Error('请先登录');
  const key = weatherKey(query);
  const { unit, city } = query;
  const params = new URLSearchParams({ unit: query.unit });
  const cached = cache.get(key);
  if (cached && cached.expires > Date.now() && isCurrentWeather(cached.value)) return cached.value;
  if (pending.has(key)) return pending.get(key)!;
  const request = (async () => {
    const result = await apiRequest<CurrentWeather>(`/weather/current?${params}`, {
      signal: AbortSignal.timeout(22_000), cache: 'no-store'
    }, token);
    if (!isCurrentWeather(result) || result.unit !== unit || result.city !== city.trim()
        || token !== localStorage.getItem(storageKeys.accessToken)) throw new Error('天气暂不可用');
    if (cache.size > 30) cache.clear();
    cache.set(key, { value: result, expires: Date.parse(result.updatedAt) + CACHE_TTL });
    return result;
  })();
  pending.set(key, request);
  try { return await request; } finally { if (pending.get(key) === request) pending.delete(key); }
}

export function requestWeatherLocation(): Promise<GeolocationCoordinates> {
  return requestCurrentPosition();
}
