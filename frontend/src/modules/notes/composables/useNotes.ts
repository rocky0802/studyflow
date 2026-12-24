import { computed, onBeforeUnmount, ref, shallowRef, watch } from 'vue';
import { ApiError } from '@/shared/api/client';
import type { Note, NoteFilter, NoteFolder, NoteInput, NoteItem, NoteOrder, NotePatch, NoteSource, NoteTag, NotesRepository } from '../types/notes';

export function useNotes(repository: () => NotesRepository) {
  const items = ref<NoteItem[]>([]);
  const folders = ref<NoteFolder[]>([]);
  const tags = ref<NoteTag[]>([]);
  const total = ref(0);
  const filter = ref<NoteFilter>('all'), filterId = ref('');
  const keyword = ref(''), order = ref<NoteOrder>('updated'), source = ref<NoteSource | ''>('');
  const page = ref(1), loading = ref(false), opening = ref(false), error = ref('');
  const note = shallowRef<Note>();
  const title = ref(''), content = ref('');
  const saving = ref(false), saveError = ref(''), conflict = ref(false);
  const online = ref(navigator.onLine);
  const dirty = computed(() => !!note.value && !note.value.deletedAt && (title.value !== note.value.title || content.value !== note.value.content));
  let searchTimer: ReturnType<typeof setTimeout> | undefined, saveTimer: ReturnType<typeof setTimeout> | undefined;
  let listing: AbortController | undefined, detail: AbortController | undefined;
  let pending: Promise<boolean> | undefined;
  let disposed = false;

  function install(value?: Note) {
    title.value = value?.title ?? '';
    content.value = value?.content ?? '';
    note.value = value;
    saveError.value = '';
    conflict.value = false;
  }
  async function refresh(withMetadata = false) {
    listing?.abort();
    const request = listing = new AbortController();
    loading.value = true;
    try {
      const repo = repository();
      const [result, nextFolders, nextTags] = await Promise.all([
        repo.list({ filter: filter.value, id: filterId.value, keyword: keyword.value, order: order.value, source: source.value || undefined, page: page.value }, request.signal),
        withMetadata ? repo.folders(request.signal) : folders.value,
        withMetadata ? repo.tags(request.signal) : tags.value
      ]);
      if (request.signal.aborted) return;
      items.value = result.items;
      total.value = result.total;
      folders.value = nextFolders;
      tags.value = nextTags;
      if (!result.items.length && page.value > 1) page.value--;
    } catch (cause) {
      if (!request.signal.aborted) error.value = errorMessage(cause);
    } finally { if (!request.signal.aborted) loading.value = false; }
  }
  async function open(id: string) {
    detail?.abort();
    const request = detail = new AbortController();
    install();
    opening.value = !!id;
    if (!id) return;
    try {
      const value = await repository().get(id, request.signal);
      if (!request.signal.aborted) install(value);
    } catch (cause) {
      if (!request.signal.aborted) error.value = errorMessage(cause);
    } finally { if (!request.signal.aborted) opening.value = false; }
  }
  async function flush(): Promise<boolean> {
    clearTimeout(saveTimer);
    if (pending && !await pending) return false;
    if (!dirty.value || !note.value) return true;
    if (pending) return flush();
    if (conflict.value) return false;
    const previous = note.value;
    const nextTitle = title.value;
    const nextContent = content.value;
    saving.value = true;
    saveError.value = '';
    pending = (async () => {
      try {
        const saved = await repository().update(previous.id, { title: nextTitle, content: nextContent }, previous.version);
        if (disposed || note.value?.id !== previous.id) return true;
        note.value = saved;
        if (title.value === nextTitle) title.value = saved.title;
        if (content.value === nextContent) content.value = saved.content;
        void refresh();
        return true;
      } catch (cause) {
        conflict.value = cause instanceof ApiError && cause.status === 409;
        saveError.value = errorMessage(cause);
        return false;
      } finally { saving.value = false; pending = undefined; }
    })();
    if (!await pending) return false;
    return dirty.value && !disposed ? flush() : true;
  }
  async function mutate<T>(task: (repo: NotesRepository) => Promise<T>) {
    if (!await flush()) throw new Error('请先处理当前笔记的保存问题');
    const result = await task(repository());
    await refresh(true);
    return result;
  }
  async function update(item: NoteItem, patch: NotePatch) {
    const current = note.value?.id === item.id;
    const saved = await mutate(repo => repo.update(item.id, patch, current ? note.value?.version ?? item.version : item.version));
    if (current && note.value?.id === saved.id) {
      note.value = saved;
    }
    return saved;
  }
  function select(value: NoteFilter, id = '') {
    filter.value = value;
    filterId.value = id;
    page.value = 1;
  }
  function connectivity() { online.value = navigator.onLine; if (online.value && dirty.value) void flush(); }
  function beforeUnload(event: BeforeUnloadEvent) { if (dirty.value || saving.value) event.preventDefault(); }
  watch([title, content], () => {
    clearTimeout(saveTimer);
    if (dirty.value && !conflict.value) saveTimer = setTimeout(() => void flush(), 1000);
  });
  watch([filter, filterId, order, source, page, keyword], (next, previous) => {
    clearTimeout(searchTimer);
    const changedFilter = next.some((value, index) => index !== 4 && value !== previous[index]);
    if (changedFilter && page.value !== 1) { page.value = 1; return; }
    if (next[5] !== previous[5]) searchTimer = setTimeout(() => void refresh(), 250);
    else void refresh();
  });
  window.addEventListener('online', connectivity);
  window.addEventListener('offline', connectivity);
  window.addEventListener('beforeunload', beforeUnload);
  onBeforeUnmount(() => {
    disposed = true;
    listing?.abort();
    detail?.abort();
    clearTimeout(searchTimer);
    clearTimeout(saveTimer);
    window.removeEventListener('online', connectivity);
    window.removeEventListener('offline', connectivity);
    window.removeEventListener('beforeunload', beforeUnload);
  });
  return { items, folders, tags, total, filter, filterId, keyword, order, source, page, loading, opening, error,
    note, title, content, saving, saveError, conflict, online, dirty, refresh, open, flush, select, install, mutate, update,
    create: (input: NoteInput) => mutate(repo => repo.create(input)) };
}

export function errorMessage(error: unknown) {
  return error instanceof Error ? error.message : '笔记操作失败，请重试';
}
