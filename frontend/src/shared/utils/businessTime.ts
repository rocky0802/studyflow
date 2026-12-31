export const BUSINESS_TIME_ZONE = 'Asia/Shanghai';
export const BUSINESS_TIME_LABEL = '\u5317\u4eac\u65f6\u95f4\uff08UTC+8\uff09';

type TimeValue = string | number | Date;

export function timeZoneLabel(zone?: string): string {
  return !zone || zone === BUSINESS_TIME_ZONE ? BUSINESS_TIME_LABEL : zone;
}

const clock = (timeZone: string) => new Intl.DateTimeFormat('sv-SE', {
  timeZone,
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
  hour: '2-digit',
  minute: '2-digit',
  second: '2-digit',
  hourCycle: 'h23',
});
const formatter = clock(BUSINESS_TIME_ZONE);

export function parseBusinessTime(value: TimeValue): Date {
  if (typeof value !== 'string') return new Date(value instanceof Date ? value.getTime() : value);
  const input = value.trim().replace(/^(\d{4}-\d{2}-\d{2}) /, '$1T');
  if (/^\d{4}-\d{2}-\d{2}$/.test(input)) return new Date(`${input}T00:00:00+08:00`);
  if (/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}(?::\d{2}(?:\.\d+)?)?$/.test(input)) {
    return new Date(`${input}+08:00`);
  }
  return new Date(input);
}

export function formatBusinessTime(
  value?: TimeValue | null,
  mode: 'full' | 'short' | 'date' | 'time' = 'full',
  zone = BUSINESS_TIME_ZONE,
): string {
  if (value == null || value === '') return '\u2014';
  const date = parseBusinessTime(value);
  if (!Number.isFinite(date.getTime())) return '\u2014';
  let text: string;
  try { text = (zone === BUSINESS_TIME_ZONE ? formatter : clock(zone)).format(date); }
  catch { return '时区不可用'; }
  if (mode === 'date') return text.slice(0, 10);
  if (mode === 'time') return text.slice(11, 16);
  return mode === 'short' ? text.slice(0, 16) : text;
}

export function businessDate(value: TimeValue = Date.now()): string {
  return formatBusinessTime(value, 'date');
}
