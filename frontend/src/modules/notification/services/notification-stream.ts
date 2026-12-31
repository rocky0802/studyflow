import { baseUrl } from '@/shared/api/client';
import { checkTransport } from '../api/transport';
import type { Preferences } from '../types/notification.types';

export type Connection = 'connecting' | 'online' | 'retrying' | 'paused' | 'closed';
interface Change { id?: string; browser?: boolean; sound?: boolean; conversation?: string; title?: string }

export function connectNotifications(token: string, changed: (name: string, data: Change) => void, status: (s: Connection) => void) {
  const delays = [2000, 4000, 8000, 16000, 30000];
  let stopped = false, failures = 0, running = false;
  let controller: AbortController | undefined;
  let retry: ReturnType<typeof setTimeout> | undefined;
  let watchdog: ReturnType<typeof setTimeout> | undefined;
  function stop() {
    stopped = true;
    controller?.abort(); clearTimeout(retry); clearTimeout(watchdog);
    window.removeEventListener('online', wake);
  }
  function wake() {
    if (stopped || running) return;
    clearTimeout(retry);
    failures = 0;
    void connect();
  }
  function alive() {
    clearTimeout(watchdog);
    watchdog = setTimeout(() => controller?.abort(), 55000);
  }
  async function connect() {
    if (stopped || running) return;
    running = true;
    let readyAt: number | undefined;
    controller = new AbortController(); alive(); status('connecting');
    try {
      checkTransport();
      const response = await fetch(`${baseUrl}/notifications/stream`, { redirect: 'error', cache: 'no-store', signal: controller.signal,
        headers: { Authorization: `Bearer ${token}`, Accept: 'text/event-stream' } });
      if (stopped) return;
      if (response.status === 401 || response.status === 403) { stop(); status('closed'); return; }
      if (!response.ok || !response.body || !response.headers.get('content-type')?.includes('text/event-stream')) throw new Error();
      const reader = response.body.getReader(), decoder = new TextDecoder();
      let buffer = '';
      while (!stopped) {
        const chunk = await reader.read();
        if (stopped || chunk.done) break;
        alive(); buffer += decoder.decode(chunk.value, {stream:true});
        if (buffer.length > 65536) throw new Error();
        const blocks = buffer.split(/\r?\n\r?\n/); buffer = blocks.pop() || '';
        for (const block of blocks) {
          const name = block.match(/^event: *(.*)$/m)?.[1]?.trim();
          if (name === 'ready' && readyAt === undefined) {
            readyAt = performance.now(); status('online'); changed(name, {});
          } else if (name?.startsWith('notification.')) {
            changed(name, JSON.parse(block.match(/^data: *(.*)$/m)?.[1] || '{}'));
          }
        }
      }
    } catch { /* The next successful handshake reconciles missed events from the database. */ }
    finally { clearTimeout(watchdog); controller?.abort(); running = false; }
    if (stopped) return;
    if (readyAt !== undefined && performance.now() - readyAt >= 60000) failures = 0;
    if (failures < delays.length && navigator.onLine !== false) {
      status('retrying');
      retry = setTimeout(connect, Math.min(30000, delays[failures++] * (0.9 + Math.random() * 0.2)));
    } else status('paused');
  }
  window.addEventListener('online', wake);
  void connect();
  return { stop, wake };
}

export function permission() {
  if (!globalThis.isSecureContext) return 'insecure';
  return typeof Notification === 'undefined' ? 'unsupported' : Notification.permission;
}
export function quietNow(p: Preferences, now = new Date()) {
  if (!p.quiet) return false;
  const time = new Intl.DateTimeFormat('en-GB',{timeZone:p.timezone,hour:'2-digit',minute:'2-digit',hourCycle:'h23'}).format(now);
  return p.start < p.end ? time >= p.start && time < p.end : time >= p.start || time < p.end;
}
export function onlineAlerts(settings: () => Preferences | null) {
  let audio: AudioContext | undefined;
  const seen = new Set<string>();
  const unlock = () => {
    if (!settings()?.sound || typeof AudioContext === 'undefined') return;
    try { audio ??= new AudioContext(); if (audio.state === 'suspended') void audio.resume().catch(()=>{}); } catch { /* autoplay policy */ }
  };
  document.addEventListener('pointerdown',unlock); document.addEventListener('keydown',unlock);
  return {
    unlock,
    close() {
      document.removeEventListener('pointerdown',unlock); document.removeEventListener('keydown',unlock);
      void audio?.close().catch(()=>{});
    },
    alert(data: Change) {
      const p=settings();
      if (!p || !data.id || seen.has(data.id) || quietNow(p)) return;
      seen.add(data.id); if (seen.size > 256) seen.delete(seen.values().next().value!);
      if (document.visibilityState==='visible' && data.conversation && document.querySelector('[data-active-conversation]')?.getAttribute('data-active-conversation')===data.conversation) return;
      if (data.browser && p.browser && permission()==='granted') {
        try { new Notification('StudyFlow', {body:data.title || '有新的学习动态', tag:data.id, silent:true}); } catch { /* in-app fallback */ }
      }
      if (data.sound && p.sound && audio?.state==='running') {
        const tone=audio.createOscillator(), gain=audio.createGain();
        tone.frequency.value=720;gain.gain.value=0.06;gain.gain.exponentialRampToValueAtTime(0.001,audio.currentTime+0.16);
        tone.connect(gain).connect(audio.destination);tone.start();tone.stop(audio.currentTime+0.17);
      }
    }
  };
}
