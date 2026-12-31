import { computed, inject, onMounted, onUnmounted, provide, shallowRef, watch, type InjectionKey } from 'vue';
import { useRoute } from 'vue-router';
import { storageKeys } from '@/shared/constants/storageKeys';
import { workspace, type Session } from '../api/workspace';

const learningPages = new Set(['chat', 'knowledge-detail', 'notes', 'note-detail', 'recording', 'recording-detail', 'ocr', 'learning']);
const events = ['pointerdown', 'keydown', 'wheel', 'touchmove'];
const HEARTBEAT_MS = 15_000;
const IDLE_MS = 30_000;
const MAX_DELAY_MS = 5_000;
const READING_LIMIT_MS = 15 * 60_000;
let pending = Promise.resolve();

type Mode = 'interaction' | 'reading' | 'recording' | 'task';
interface Run {
  mode: Mode;
  token: string;
  path: string;
  lastInput: number;
  deadline: number;
  available: () => boolean;
  taskId?: string;
  session?: Session;
  timer?: number;
}
interface ReadingTimer {
  active: () => boolean;
  start: (available: () => boolean) => void;
  stop: () => void;
}
const readingTimer: InjectionKey<ReadingTimer> = Symbol('learning-reading-timer');
interface TaskTimer {
  activeId: () => string | undefined;
  start: (id: string) => void;
  stop: (id: string) => void;
}
const taskTimer: InjectionKey<TaskTimer> = Symbol('learning-task-timer');

export function useReadingTimer() { return inject(readingTimer, undefined); }
export function useTaskTimer() { return inject(taskTimer, undefined); }

// Let the dashboard wait briefly for any in-flight heartbeat and close request.
export function pendingSessionEnd() { return pending; }

function enqueue(action: () => Promise<void>) {
  pending = pending.then(action).catch(() => {
    // A lost close is bounded by the server lease; never replay missed time.
  });
}

export function useLearningSession(recording?: { status: string; activeRecordId: string | null }, enabled = () => true) {
  const route = useRoute();
  const current = shallowRef<Run>();
  const accessToken = () => localStorage.getItem(storageKeys.accessToken);
  let retry: { token: string; until: number } | undefined;
  let recordingToken: string | null = null;
  let recordingId: string | null = null;

  function focused(mode: Mode = 'interaction') {
    return enabled() && !document.hidden && document.hasFocus()
      && (mode === 'task' ? route.meta.requiresAuth === true : learningPages.has(String(route.name)));
  }

  function valid(run: Run) {
    const now = performance.now();
    return current.value === run && run.token === accessToken() && (run.mode === 'task' || run.path === route.fullPath)
      && focused(run.mode) && run.available() && now < run.deadline
      && (run.mode !== 'interaction' || now - run.lastInput < IDLE_MS);
  }

  function stop(run = current.value) {
    if (!run || current.value !== run) return;
    current.value = undefined;
    window.clearTimeout(run.timer);
    if (run.session) {
      const id = run.session.id;
      enqueue(async () => { await workspace.finish(id, run.token); });
    }
  }

  function failed(run: Run) {
    retry = { token: run.token, until: performance.now() + HEARTBEAT_MS };
    stop(run);
  }

  function heartbeat(run: Run, due: number) {
    run.timer = window.setTimeout(() => {
      enqueue(async () => {
        if (!run.session || !valid(run) || performance.now() - due > MAX_DELAY_MS) { stop(run); return; }
        try {
          run.session = await workspace.heartbeat(run.session, run.token, run.taskId);
          if (run.session.endedAt || !valid(run)) stop(run);
          else heartbeat(run, due + HEARTBEAT_MS);
        } catch { failed(run); }
      });
    }, Math.max(0, Math.min(run.deadline, due) - performance.now()));
  }

  function start(mode: Mode, available = () => true, taskId?: string) {
    const token = accessToken();
    const now = performance.now();
    if (!token || !focused(mode) || !available() || (retry?.token === token && now < retry.until)) return;
    // An explicit task owns the single session, even while reading or recording.
    if (current.value?.mode === 'task' && valid(current.value) && (!taskId || current.value.taskId === taskId)) return;
    stop();
    const run: Run = {
      mode, token, path: route.fullPath, lastInput: now, available, taskId,
      deadline: mode === 'reading' || mode === 'task' ? now + READING_LIMIT_MS : Infinity
    };
    current.value = run;
    enqueue(async () => {
      if (!valid(run) || performance.now() - now > MAX_DELAY_MS) { stop(run); return; }
      try {
        const sentAt = performance.now();
        const session = await workspace.start(run.token);
        if (!valid(run)) {
          stop(run);
          await workspace.finish(session.id, run.token);
          return;
        }
        run.session = session;
        heartbeat(run, sentAt + HEARTBEAT_MS);
      } catch { failed(run); }
    });
  }

  function recordingAvailable() {
    return !!recordingId && recordingToken === accessToken() && recording?.status === 'recording'
      && recording.activeRecordId === recordingId && (route.name === 'recording' || route.name === 'recording-detail');
  }

  if (recording) watch(() => [recording.status, recording.activeRecordId] as const, ([status, id], [previous]) => {
    if (status === 'requesting') {
      recordingToken = accessToken();
      recordingId = null;
    }
    if (status === 'recording' && previous === 'requesting') recordingId = id;
    if (current.value?.mode === 'recording' && !recordingAvailable()) stop();
    if (status !== previous && recordingAvailable()) start('recording', recordingAvailable);
  }, { flush: 'sync' });

  function input(event: Event) {
    if (!event.isTrusted || !focused() || !(event.target instanceof Element)
      || !event.target.closest('.app-main') || event.target.closest('[data-learning-control]')) return;
    const run = current.value;
    if (run && valid(run)) {
      run.lastInput = performance.now();
    } else {
      stop(run);
      if (recordingAvailable()) start('recording', recordingAvailable);
      else if (route.name !== 'learning') start('interaction');
    }
  }

  function stopCurrent() { stop(); }
  function tokenChanged(event: StorageEvent) {
    if ((event.key === storageKeys.accessToken || event.key === null) && current.value?.token !== accessToken()) stop();
  }

  const reading = computed(() => current.value?.mode === 'reading');
  provide(readingTimer, {
    active: () => reading.value,
    start: available => start('reading', available),
    stop: () => { if (reading.value) stop(); }
  });
  provide(taskTimer, {
    activeId: () => current.value?.taskId,
    start: id => start('task', undefined, id),
    stop: id => { if (current.value?.taskId === id) stop(); }
  });

  watch(() => route.fullPath, () => {
    const run = current.value;
    if (run && (run.mode !== 'task' || !valid(run))) stop(run);
  }, { flush: 'sync' });
  onMounted(() => {
    for (const name of events) window.addEventListener(name, input, { passive: true, capture: true });
    for (const name of ['blur', 'pagehide']) window.addEventListener(name, stopCurrent);
    window.addEventListener('storage', tokenChanged);
    document.addEventListener('visibilitychange', stopCurrent);
  });
  onUnmounted(() => {
    stop();
    for (const name of events) window.removeEventListener(name, input, true);
    for (const name of ['blur', 'pagehide']) window.removeEventListener(name, stopCurrent);
    window.removeEventListener('storage', tokenChanged);
    document.removeEventListener('visibilitychange', stopCurrent);
  });
  return stopCurrent;
}
