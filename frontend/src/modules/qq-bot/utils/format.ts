import { formatBusinessTime } from '../../../shared/utils/businessTime';
export function botTime(value?: string) {
  const text = formatBusinessTime(value);
  return text === '—' ? '暂无' : text;
}
export function duration(ms?: number | null) {
  if (ms == null || !Number.isFinite(ms) || ms < 0) return '暂无';
  return ms < 1000 ? `${ms} ms` : `${(ms / 1000).toFixed(2)} s`;
}
