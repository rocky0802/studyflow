/** Single session transport boundary. SSE can implement this interface when a backend endpoint exists. */
export interface NotificationTransport { start(onChange: () => void): void; stop(): void }

export function createNotificationPolling(intervalMs: number): NotificationTransport {
  let timer: ReturnType<typeof setInterval> | undefined;
  return {
    start(onChange) {
      if (timer) return;
      timer = setInterval(() => { if (document.visibilityState === 'visible') onChange(); }, Math.max(intervalMs, 15000));
    },
    stop() { clearInterval(timer); timer = undefined; }
  };
}
