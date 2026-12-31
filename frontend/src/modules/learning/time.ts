export function wallTime(value: string | null, timezone: string) {
  if (!value) return '';
  return new Intl.DateTimeFormat('sv-SE', {
    timeZone: timezone, year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', hourCycle: 'h23'
  }).format(new Date(value)).replace(' ', 'T');
}

export function fromWallTime(value: string, timezone: string) {
  if (!value) return null;
  const requested = Date.parse(`${value}Z`);
  let time = requested;
  for (let attempt = 0; attempt < 4; attempt++) {
    const iso = new Date(time).toISOString();
    const asWall = wallTime(iso, timezone);
    if (asWall === value) return iso;
    time += requested - Date.parse(`${asWall}Z`);
  }
  throw new Error('该本地时间因时区转换不存在，请另选时间。');
}

export function addDays(date: string, days: number) {
  const value = new Date(`${date}T00:00:00Z`);
  value.setUTCDate(value.getUTCDate() + days);
  return value.toISOString().slice(0, 10);
}
