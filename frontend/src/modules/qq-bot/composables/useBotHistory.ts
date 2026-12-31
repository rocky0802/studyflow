import { computed, onMounted, onUnmounted, reactive, ref, watch } from 'vue';
import { qqBotApi } from '../api/qq-bot.api';
import type { HistoryKind, HistoryPage, HistoryFilter, ClearHistory, HistoryRecord } from '../types/qq-bot.types';

export function useBotHistory(kind: HistoryKind, initialBot: string, sync: () => void) {
  const filters = reactive<HistoryFilter>({ botId: initialBot });
  const filter = computed<HistoryFilter>(() => Object.fromEntries(Object.entries(filters)
    .filter(([, value]) => value?.trim()).map(([key, value]) => [key, value.trim()])));
  const result = ref<HistoryPage>(); const selected = ref<string[]>([]);
  const loading = ref(false); const deleting = ref(false); const auto = ref(false);
  const notice = ref(''); const error = ref('');
  const detail = ref<HistoryRecord>(); const pending = ref<string[] | ClearHistory>();
  const rows = computed(() => result.value?.items ?? []);
  const scope = computed(() => Object.keys(filter.value).some(k => k !== 'botId') ? 'FILTERED' : filter.value.botId ? 'BOT' : 'ALL');
  const all = computed({ get: () => !!rows.value.length && rows.value.every(r => selected.value.includes(r.id)),
    set: (checked: boolean) => { selected.value = checked ? rows.value.map(r => r.id) : []; } });
  let active: AbortController | undefined, timer: number, debounce: number, disposed = false, detailRequest = 0;
  function cancel() { window.clearTimeout(debounce); active?.abort(); active = undefined; loading.value = false; }
  function failure(e: unknown) { error.value = e instanceof Error ? e.message : '操作失败，请稍后重试'; }
  async function requestPage(page: number, pageSize: number) {
    if (disposed || deleting.value || pending.value) return;
    cancel();
    const controller = active = new AbortController();
    loading.value = true; error.value = '';
    try {
      const data = await qqBotApi.history(kind, filter.value, page, AbortSignal.any([controller.signal, AbortSignal.timeout(15000)]), pageSize);
      if (controller === active) return data;
    } catch (e) { if (controller === active) failure(e); }
    finally { if (controller === active) { active = undefined; loading.value = false; } }
  }
  async function load(page = result.value?.page ?? 1, update = true) {
    const data = await requestPage(page, 12);
    if (!data || disposed || pending.value) return;
    result.value = data;
    selected.value = selected.value.filter(id => data.items.some(row => row.id === id));
    if (update) sync();
  }
  async function exportLogs() {
    if (kind === 'logs' && !loading.value) return (await requestPage(1, 500))?.items;
  }
  watch(filter, () => {
    cancel(); detailRequest++; selected.value = []; result.value = undefined; notice.value = '';
    debounce = window.setTimeout(() => void load(1, false), 250);
  });
  function ask(ids?: string[]) {
    if (!result.value || deleting.value || pending.value) return;
    cancel(); detailRequest++; notice.value = ''; error.value = '';
    pending.value = ids ? [...ids] : { scope: scope.value, before: result.value.before, filter: { ...filter.value } };
  }
  async function confirm() {
    if (!pending.value || deleting.value) return;
    deleting.value = true;
    const action = pending.value; const page = result.value?.page;
    try {
      const { deletedCount } = await qqBotApi.deleteHistory(kind, action);
      if (disposed) return;
      notice.value = `已删除 ${deletedCount} 条记录`;
      selected.value = []; detail.value = undefined; detailRequest++; result.value = undefined;
    } catch (e) { failure(e); return; }
    finally { deleting.value = false; pending.value = undefined; }
    sync(); await load(page, false);
  }
  async function show(row: HistoryRecord) {
    const version = ++detailRequest;
    try {
      const value = 'content' in row ? await qqBotApi.detail(row.id) : row;
      if (version === detailRequest && !pending.value) detail.value = value;
    } catch (e) { if (version === detailRequest) failure(e); }
  }
  async function copy(text: string) {
    try { await navigator.clipboard.writeText(text); notice.value = '已复制完整内容'; error.value = ''; }
    catch { error.value = '复制失败，请在详情中手动复制'; }
  }
  onMounted(() => {
    void load(1);
    timer = window.setInterval(() => { if (auto.value && !loading.value && !detail.value && !selected.value.length) void load(); }, 15000);
  });
  onUnmounted(() => { disposed = true; detailRequest++; cancel(); window.clearInterval(timer); });
  return { filters, result, rows, selected, loading, deleting, auto, notice, error, detail, pending, scope, all, load, ask, confirm, show, copy, exportLogs };
}
