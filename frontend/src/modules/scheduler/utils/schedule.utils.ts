import type { TaskSchedule, SchedulePreview } from '../types/scheduler.types';

type Wall = { year: number; month: number; day: number; hour: number; minute: number; second: number };
const formatters = new Map<string, Intl.DateTimeFormat>();
function formatter(zone: string) {
  let fmt = formatters.get(zone);
  if (!fmt) { fmt = new Intl.DateTimeFormat('en-CA', { timeZone: zone, year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', second: '2-digit', hourCycle: 'h23' }); formatters.set(zone, fmt); }
  return fmt;
}
export function wallAt(instant: number, zone: string): Wall {
  const parts = Object.fromEntries(formatter(zone).formatToParts(new Date(instant)).filter(p => p.type !== 'literal').map(p => [p.type, Number(p.value)]));
  return parts as Wall;
}
function wallStamp(w: Wall) { return Date.UTC(w.year, w.month - 1, w.day, w.hour, w.minute, w.second); }
function sameWall(a: Wall, b: Wall) { return wallStamp(a) === wallStamp(b); }
/** Discover both offsets near a wall date. Gaps yield none; folds consistently use the earlier instant once. */
export function wallToInstant(value: string, zone: string): number | null {
  const match = /^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2})(?::(\d{2}))?$/.exec(value);
  if (!match) return null;
  const [, y, m, d, h, min, sec] = match;
  const desired: Wall = { year: Number(y), month: Number(m), day: Number(d), hour: Number(h), minute: Number(min), second: Number(sec || 0) };
  const stamp = wallStamp(desired);
  const normalized = new Date(stamp);
  if (normalized.getUTCFullYear() !== desired.year || normalized.getUTCMonth() + 1 !== desired.month || normalized.getUTCDate() !== desired.day || desired.hour > 23 || desired.minute > 59 || desired.second > 59) return null;
  const candidates = new Set<number>();
  for (const offsetHours of [-36, -12, 0, 12, 36]) { const probe = stamp + offsetHours * 3600000; candidates.add(stamp - (wallStamp(wallAt(probe, zone)) - probe)); }
  const valid = [...candidates].filter(ms => sameWall(wallAt(ms, zone), desired)).sort((a, b) => a - b);
  return valid[0] ?? null;
}
function numberField(field: string, min: number, max: number, question = false): number[] {
  if (question && field === '?') field = '*';
  const result = new Set<number>();
  for (const item of field.split(',')) {
    if (!/^(\*|\d+(-\d+)?)(\/\d+)?$/.test(item)) throw new Error('当前支持数字、*、范围、列表和步长；L/W/# 需由后端预览，不在演示模式中接受。');
    const [range = '', stepText] = item.split('/'); const step = stepText == null ? 1 : Number(stepText);
    let [lo, hi] = range === '*' ? [min, max] : range.split('-').map(Number);
    if (hi == null) hi = stepText ? max : lo;
    if (lo == null || hi == null || lo < min || hi > max || lo > hi || !Number.isInteger(step) || step < 1 || step > max - min + 1) throw new Error(`Cron 字段超出范围 ${min}–${max}，或步长无效。`);
    for (let i = lo; i <= hi; i += step) result.add(i);
  }
  return [...result].sort((a, b) => a - b);
}
export function parseSpringCron(expression: string) {
  const fields = expression.trim().split(/\s+/);
  if (fields.length !== 6) throw new Error('请使用 Spring 六字段：秒 分 时 日 月 星期，不接受 Linux 五字段。');
  const [s = '', m = '', h = '', d = '', mon = '', w = ''] = fields;
  return { seconds: numberField(s, 0, 59), minutes: numberField(m, 0, 59), hours: numberField(h, 0, 23), days: numberField(d, 1, 31, true), months: numberField(mon, 1, 12), weekdays: numberField(w, 0, 7, true).map(v => v === 7 ? 0 : v) };
}
export function cronError(expression: string) { try { parseSpringCron(expression); return ''; } catch (e) { return e instanceof Error ? e.message : 'Cron 表达式无效'; } }
export function validateSchedule(s: TaskSchedule): string[] {
  const errors: string[] = [];
  try { formatter(s.timezone).format(new Date()); } catch { return ['请选择有效的 IANA 执行时区。']; }
  if (!/^\d{4}-\d{2}-\d{2}$/.test(s.startDate) || wallToInstant(`${s.startDate}T00:00`, s.timezone) == null) errors.push('请选择有效的开始日期。');
  if (s.endDate && (s.endDate < s.startDate || wallToInstant(`${s.endDate}T23:59:59`, s.timezone) == null)) errors.push('结束日期必须不早于开始日期。');
  if (s.expiresAt && wallToInstant(s.expiresAt, s.timezone) == null) errors.push('过期时间无效，或落在夏令时跳过时段。');
  if (!/^([01]\d|2[0-3]):[0-5]\d$/.test(s.time)) errors.push('请设置有效执行时间。');
  if (s.scheduleType === 'once' && wallToInstant(s.onceAt, s.timezone) == null) errors.push('单次执行日期无效，或落在夏令时跳过时段。');
  if (s.scheduleType === 'weekly' && (!s.weekdays.length || s.weekdays.some(v => v < 0 || v > 6 || !Number.isInteger(v)))) errors.push('请至少选择一个有效星期。');
  if (s.scheduleType === 'monthly' && (!Number.isInteger(s.monthDay) || s.monthDay < 1 || s.monthDay > 31)) errors.push('每月日期应为 1–31。');
  if (s.scheduleType === 'interval' && (!Number.isInteger(s.interval) || s.interval < 1 || s.interval > 10000)) errors.push('固定间隔应为 1–10000 的整数。');
  if (s.scheduleType === 'cron') { const message = cronError(s.cronExpression); if (message) errors.push(message); }
  if (s.maxRuns != null && (!Number.isInteger(s.maxRuns) || s.maxRuns < 1 || s.maxRuns > 100000)) errors.push('最大执行次数应为 1–100000。');
  return errors;
}
function dateText(w: Pick<Wall, 'year' | 'month' | 'day'>) { return `${w.year}-${String(w.month).padStart(2, '0')}-${String(w.day).padStart(2, '0')}`; }

/** Pure forecast, never an executor. Calendar arithmetic is done in the task's IANA zone. */
export function previewSchedule(s: TaskSchedule, options: { after?: number; before?: number; count?: number; remainingRuns?: number } = {}): SchedulePreview {
  const errors = validateSchedule(s); if (errors.length) throw new Error(errors[0]);
  const after = options.after ?? Date.now();
  const count = Math.min(options.count ?? 5, options.remainingRuns ?? s.maxRuns ?? 100000, 2000);
  const start = wallToInstant(`${s.startDate}T00:00`, s.timezone)!;
  const end = Math.min(options.before ?? Infinity, s.endDate ? wallToInstant(`${s.endDate}T23:59:59`, s.timezone)! : Infinity, s.expiresAt ? wallToInstant(s.expiresAt, s.timezone)! : Infinity);
  const times: string[] = [];
  const add = (ms: number | null) => { if (ms != null && ms > after && ms >= start && ms <= end && times.length < count) times.push(new Date(ms).toISOString()); };
  const note = '本地预计 · 月份缺失日期跳过；夏令时缺失时刻跳过，重复时刻取较早一次。正式执行以后端为准。';
  if (count <= 0 || end <= after) return { times, note };
  if (s.scheduleType === 'once') { add(wallToInstant(s.onceAt, s.timezone)); return { times, note }; }
  if (s.scheduleType === 'interval') {
    const step = s.interval * { minutes: 60000, hours: 3600000, days: 86400000 }[s.intervalUnit];
    const anchor = wallToInstant(`${s.startDate}T${s.time}`, s.timezone);
    if (anchor == null) throw new Error('固定间隔起始时间落在夏令时缺失时刻，请调整。');
    for (let ms = anchor + Math.max(0, Math.floor((after - anchor) / step) + 1) * step; times.length < count && ms <= end; ms += step) add(ms);
    return { times, note: `${note} 固定间隔“天”为 24 小时，不等同本地每日。` };
  }
  const cron = s.scheduleType === 'cron' ? parseSpringCron(s.cronExpression) : null;
  const lower = wallAt(Math.max(after, start), s.timezone);
  const date = new Date(Date.UTC(lower.year, lower.month - 1, lower.day));
  const horizon = Math.min(end, after + 8 * 366 * 86400000);
  for (let days = 0; days < 8 * 366 && times.length < count; days++, date.setUTCDate(date.getUTCDate() + 1)) {
    if (date.getTime() > horizon + 86400000) break;
    const y = date.getUTCFullYear(), m = date.getUTCMonth() + 1, d = date.getUTCDate(), w = date.getUTCDay();
    if (s.scheduleType === 'weekly' && !s.weekdays.includes(w) || s.scheduleType === 'monthly' && s.monthDay !== d || cron && (!cron.days.includes(d) || !cron.months.includes(m) || !cron.weekdays.includes(w))) continue;
    const day = dateText({ year: y, month: m, day: d });
    const [hour = 0, minute = 0] = s.time.split(':').map(Number);
    for (const h of cron?.hours || [hour]) for (const min of cron?.minutes || [minute]) for (const sec of cron?.seconds || [0]) {
      if (times.length >= count) break;
      if (day === dateText(lower) && h * 3600 + min * 60 + sec < lower.hour * 3600 + lower.minute * 60 + lower.second - 7200) continue;
      add(wallToInstant(`${day}T${String(h).padStart(2, '0')}:${String(min).padStart(2, '0')}:${String(sec).padStart(2, '0')}`, s.timezone));
    }
  }
  return { times, note: times.length < count ? `${note} 在未来八年与有效期内仅找到 ${times.length} 次。` : note };
}
