import { computed, onMounted, onScopeDispose, reactive, ref, watch } from 'vue';
import { useUserStore } from '@/modules/auth/stores/user.store';
import { ApiError } from '@/shared/api/client';
import { ocrApi } from '../api/ocr.api';
import { imageLimits, ocrPlatform } from '../utils/image.utils';
import { isTerminal } from '../types/ocr.types';
import type { OcrCapabilities, OcrHistoryQuery, OcrImageEdit, OcrItem, OcrSettings, OcrTask } from '../types/ocr.types';

export function useOcrWorkspace() {
  const user = useUserStore();
  const items = ref<OcrItem[]>([]); const currentId = ref('');
  const current = computed(() => items.value.find(item => item.localId === currentId.value));
  const capabilities = ref<OcrCapabilities>(); const capabilityLoading = ref(false); const serviceError = ref('');
  const notice = ref(''); const error = ref(''); const uploading = ref(false); const running = ref(false);
  const settings = reactive<OcrSettings>({ mode: 'GENERAL', engineId: '', language: '', options: [], range: 'IMAGE' });
  const engine = computed(() => capabilities.value?.engines.find(item => item.id === settings.engineId));
  const canRecognize = computed(() => Boolean(engine.value?.available && engine.value.supportedModes.includes(settings.mode)));
  const history = ref<OcrTask[]>([]); const historyTotal = ref(0); const historyLoading = ref(false); const historyError = ref('');
  const historyQuery = reactive<OcrHistoryQuery>({ keyword: '', mode: '', status: '', date: '', page: 1 });
  const controllers = new Set<AbortController>(); const cancelRequested = new Set<string>();
  const observing = new Set<string>();
  let disposed = false, epoch = 0, batchStop = false, historySequence = 0, invalidated = false;
  const ownerToken = localStorage.getItem('token');
  const active = () => !disposed && !invalidated && localStorage.getItem('token') === ownerToken;
  const controller = () => { const value = new AbortController(); controllers.add(value); return value; };
  const message = (cause: unknown) => cause instanceof Error ? cause.message : '请求未完成，请检查网络后重试。';
  const modeAvailable = (mode: OcrSettings['mode']) => Boolean(capabilities.value?.engines.some(e => e.available && e.supportedModes.includes(mode)));
  async function loadCapabilities() {
    const abort = controller(); capabilityLoading.value = true; serviceError.value = '';
    try {
      const value = await ocrApi.capabilities(abort.signal);
      if (!active()) return;
      if (!value || !Array.isArray(value.engines) || !Array.isArray(value.languages)) throw new Error('OCR 能力接口返回格式不正确。');
      capabilities.value = value;
      const available = value.engines.find(item => item.available && item.supportedModes.includes(settings.mode));
      if (!available) { settings.mode = value.engines.find(item => item.available)?.supportedModes[0] || 'GENERAL'; }
      chooseMode(settings.mode);
      if (!value.engines.some(item => item.available)) serviceError.value = value.engines[0]?.unavailableReason || '暂无可用 OCR 引擎，请联系管理员接入识别服务。';
      if (value.history) void loadHistory();
    } catch (cause) {
      if (active()) { capabilities.value = undefined; serviceError.value = cause instanceof ApiError && [404, 405, 501].includes(cause.status) ? 'OCR 服务尚未接入，图片可在本地预览和编辑，暂时无法真实识别。' : message(cause); }
    } finally { controllers.delete(abort); if (active()) capabilityLoading.value = false; }
  }
  function chooseMode(mode: OcrSettings['mode']) {
    settings.mode = mode;
    if (!engine.value?.supportedModes.includes(mode) || !engine.value.available) settings.engineId = capabilities.value?.engines.find(item => item.available && item.supportedModes.includes(mode))?.id || '';
    chooseEngine();
  }
  function chooseEngine() {
    const languages = engine.value?.supportedLanguages || [];
    if (!languages.includes(settings.language)) settings.language = languages[0] || '';
    settings.options = settings.options.filter(option => engine.value?.options?.includes(option));
  }
  watch(() => [settings.mode, settings.engineId, settings.language, settings.options.join(',')], () => {
    for (const item of items.value) if (item.result && !item.sample) item.stale = true;
  });
  async function addFiles(files: Iterable<File>) {
    if (uploading.value) return; uploading.value = true; error.value = ''; notice.value = '';
    const failures: string[] = []; let added = 0;
    const limit = Math.min(imageLimits.maxBatchSize, capabilities.value?.maxBatchSize || imageLimits.maxBatchSize);
    try {
      for (const file of files) {
        if (!active()) break;
        if (items.value.filter(item => item.file).length >= limit) { failures.push(`单批最多添加 ${limit} 张图片，请先移除部分图片。`); break; }
        try {
          const value = await ocrPlatform.validateImage(file, { ...imageLimits, maxFileSize: Math.min(imageLimits.maxFileSize, capabilities.value?.maxFileSize || imageLimits.maxFileSize), maxPixels: Math.min(imageLimits.maxPixels, capabilities.value?.maxPixels || imageLimits.maxPixels) });
          if (!active()) break;
          const localId = crypto.randomUUID();
          items.value.push({ localId, file: value.file, previewUrl: ocrPlatform.createPreview(value.file), width: value.width, height: value.height, edit: { rotation: 0 }, text: '', dirty: false, stale: false,
            task: { id: '', fileName: file.name, fileSize: file.size, mode: settings.mode, engineId: '', language: '', status: 'PENDING', createdAt: new Date().toISOString() } });
          if (!added) currentId.value = localId; added++;
        } catch (cause) { failures.push(message(cause)); }
      }
      if (active()) { error.value = failures.join('\n'); if (added) notice.value = `已添加 ${added} 张图片，仅在本机预览，尚未上传。`; }
    } finally { if (active()) uploading.value = false; }
  }
  function setEdit(edit: OcrImageEdit) {
    const item = current.value; if (!item || !item.file || itemBusy(item)) return;
    item.edit = edit; if (item.result) item.stale = true; settings.range = edit.crop ? 'CROP' : 'IMAGE';
  }
  function editText(text: string) { const item = current.value; if (!item || itemBusy(item)) return; item.text = text; item.dirty = Boolean(item.structuredDirty) || text !== (item.savedText ?? item.result?.originalText ?? ''); }
  function itemBusy(item: OcrItem) { return item.task.status !== 'PENDING' && !isTerminal(item.task.status); }
  function removeLocal(item: OcrItem) {
    if (itemBusy(item)) { error.value = '请先取消或等待该任务结束，再移除图片。'; return; }
    if (item.previewUrl) ocrPlatform.releasePreview(item.previewUrl);
    items.value = items.value.filter(value => value.localId !== item.localId);
    if (currentId.value === item.localId) currentId.value = items.value[0]?.localId || '';
  }
  async function pause(ms: number, signal: AbortSignal) {
    await new Promise<void>((resolve, reject) => {
      const done = () => { signal.removeEventListener('abort', abort); resolve(); };
      const timer = window.setTimeout(done, ms);
      const abort = () => { window.clearTimeout(timer); signal.removeEventListener('abort', abort); reject(new DOMException('Aborted', 'AbortError')); };
      signal.addEventListener('abort', abort, { once: true }); if (signal.aborted) abort();
    });
  }
  async function follow(item: OcrItem, abort: AbortController) {
    if (observing.has(item.localId)) return;
    observing.add(item.localId);
    try {
    let failures = 0;
    while (active() && !abort.signal.aborted) {
      if (isTerminal(item.task.status)) break;
      await pause(Math.min(1200 * 2 ** failures, 12000), abort.signal);
      try {
        const task = await ocrApi.task(item.task.id, abort.signal); if (!active()) return;
        item.task = task; failures = 0;
      } catch (cause) {
        if (!active() || abort.signal.aborted) return;
        if (cause instanceof ApiError && [401, 403, 404].includes(cause.status)) throw cause;
        if (++failures >= 5) throw new Error('多次无法同步任务状态，任务可能仍在服务器运行。请通过历史记录重新打开，避免重复提交。');
        notice.value = '任务状态同步中断，正在退避重试…';
      }
    }
    if (active() && item.task.status === 'COMPLETED') {
      const result = await ocrApi.result(item.task.id, abort.signal); if (!active()) return;
      if (item.dirty) { notice.value = '服务器结果已就绪，当前校对内容未被覆盖；请保存或导出编辑内容后重新打开记录。'; return; }
      item.result = result; item.originalResult = structuredClone(result); item.text = result.editedText ?? result.originalText; item.savedText = item.text; item.dirty = false; item.structuredDirty = false; item.stale = false;
      if (!item.text.trim() && !result.tables?.length && !result.formulas?.length && !result.questions?.length) notice.value = '未识别到有效文字，请检查图片清晰度、裁剪区域或更换引擎。';
    }
    } finally { observing.delete(item.localId); }
  }
  async function processItem(item: OcrItem, snapshot: OcrSettings) {
    const abort = controller(); cancelRequested.delete(item.localId); item.task.errorMessage = undefined;
    try {
      if (item.file) {
        item.task = { ...item.task, id: '', status: 'UPLOADING', progress: undefined, errorMessage: undefined };
        item.task.status = 'UPLOADING';
        const file = await ocrPlatform.editedImage(item.file, item.edit);
        if (file.size > Math.min(imageLimits.maxFileSize, capabilities.value?.maxFileSize || imageLimits.maxFileSize)) throw new Error('编辑后图片超过服务大小限制，请缩小裁剪区域或压缩原图。');
        if (!active() || cancelRequested.has(item.localId)) { item.task.status = 'CANCELED'; return; }
        const uploaded = await ocrApi.upload(file, abort.signal);
        if (!active()) return;
        item.task.fileId = uploaded.id;
        if (cancelRequested.has(item.localId)) { item.task.status = 'CANCELED'; return; }
        item.task = await ocrApi.create(uploaded.id, { ...snapshot, splitRatio: item.edit.splitRatio, range: item.edit.crop ? 'CROP' : 'IMAGE' }, abort.signal);
        item.resultEdit = { ...item.edit, crop: item.edit.crop ? { ...item.edit.crop } : undefined };
      } else if (item.task.id) { item.task = await ocrApi.retry(item.task.id, abort.signal); }
      if (!active()) return;
      if (cancelRequested.has(item.localId) && !isTerminal(item.task.status) && capabilities.value?.cancellation) item.task = await ocrApi.cancel(item.task.id);
      await follow(item, abort);
    } catch (cause) {
      if (active() && !abort.signal.aborted) {
        if (item.task.id) {
          // Do not claim that a server task failed when only its observation failed.
          item.task.errorMessage = message(cause); error.value = message(cause);
        } else { item.task.status = 'FAILED'; item.task.errorMessage = message(cause); }
      }
    } finally { controllers.delete(abort); }
  }
  async function start(batch = false, failuresOnly = false) {
    if (running.value || !canRecognize.value || !settings.language) return;
    const targets = (batch ? items.value : current.value ? [current.value] : []).filter(item => !item.sample && !itemBusy(item) && (item.file || item.task.status === 'FAILED') && (!failuresOnly || item.task.status === 'FAILED'));
    if (!targets.length) return;
    if (targets.some(item => item.result) && !window.confirm('重新识别将替换所选图片当前的识别结果及编辑内容，是否继续？')) return;
    if (engine.value?.thirdParty && !window.confirm('当前引擎会由后端把所选图片发送至第三方视觉服务，是否继续？')) return;
    running.value = true; batchStop = false; error.value = ''; notice.value = '';
    const snapshot: OcrSettings = { ...settings, options: [...settings.options] };
    // Serial execution is below every positive backend concurrency limit.
    try { for (const item of targets) { if (!active() || batchStop) break; item.dirty = false; item.structuredDirty = false; await processItem(item, snapshot); } }
    finally { if (active()) { running.value = false; if (capabilities.value?.history) void loadHistory(); } }
  }
  async function cancel(item: OcrItem) {
    if (item.task.status === 'PENDING') { item.task.status = 'CANCELED'; return; }
    cancelRequested.add(item.localId);
    if (!item.task.id || item.task.status === 'UPLOADING') { notice.value = '已请求停止，将在当前上传请求结束后停止创建识别任务。'; return; }
    if (!capabilities.value?.cancellation) { error.value = '当前引擎不支持服务器任务取消，请等待任务结束。'; return; }
    try { const task = await ocrApi.cancel(item.task.id); if (active()) item.task = task; }
    catch (cause) { if (active()) error.value = message(cause); }
  }
  function stopBatch() { batchStop = true; for (const item of items.value) if (item.task.status === 'PENDING') item.task.status = 'CANCELED'; notice.value = '已停止继续提交批量任务，服务器上运行的任务需要单独取消。'; }
  async function loadHistory() {
    if (!capabilities.value?.history) return;
    const version = ++historySequence; const abort = controller(); historyLoading.value = true; historyError.value = '';
    try { const value = await ocrApi.tasks({ ...historyQuery }, abort.signal); if (active() && version === historySequence) { history.value = value.items; historyTotal.value = value.total; } }
    catch (cause) { if (active() && version === historySequence) historyError.value = message(cause); }
    finally { controllers.delete(abort); if (active() && version === historySequence) historyLoading.value = false; }
  }
  async function openHistory(task: OcrTask) {
    const existing = items.value.find(item => item.task.id === task.id);
    if (existing) {
      currentId.value = existing.localId;
      if (!existing.dirty && !observing.has(existing.localId)) {
        const abort = controller();
        try { existing.task = await ocrApi.task(task.id, abort.signal); if (active()) await follow(existing, abort); }
        catch (cause) { if (active()) error.value = message(cause); }
        finally { controllers.delete(abort); }
      }
      return;
    }
    const item: OcrItem = { localId: crypto.randomUUID(), width: 0, height: 0, edit: { rotation: 0 }, task: { ...task }, text: '', dirty: false, stale: false };
    items.value.push(item); currentId.value = item.localId;
    const reactiveItem = items.value.find(value => value.localId === item.localId)!;
    const abort = controller(); try { await follow(reactiveItem, abort); } catch (cause) { if (active()) error.value = message(cause); } finally { controllers.delete(abort); }
  }
  async function deleteHistory(tasks: OcrTask[], deleteSource: boolean) {
    const affected = items.value.filter(item => tasks.some(task => task.id === item.task.id));
    if (affected.some(item => item.dirty) && !window.confirm('选中记录中有未保存的校对内容，删除会同时丢弃这些编辑。是否继续？')) return;
    let deleteError = '';
    for (const task of tasks) {
      try { await ocrApi.remove(task.id, deleteSource); if (!active()) return; const local = items.value.find(item => item.task.id === task.id); if (local && !itemBusy(local)) removeLocal(local); }
      catch (cause) { if (active()) deleteError = `${task.fileName}：${message(cause)}`; break; }
    }
    await loadHistory();
    if (active() && deleteError) historyError.value = deleteError;
  }
  async function saveResult() {
    const item = current.value; if (!item?.result || item.sample || itemBusy(item) || !capabilities.value?.resultEditing) return;
    const text = item.text; const localEpoch = epoch;
    const structure = () => JSON.stringify({ latex: item.result?.latex, formulas: item.result?.formulas, tables: item.result?.tables, questions: item.result?.questions });
    const snapshot = structure();
    try { const saved = await ocrApi.saveResult(item.task.id, { editedText: text, version: item.result.version, latex: item.result.latex, formulas: item.result.formulas, tables: item.result.tables, questions: item.result.questions }); if (active() && localEpoch === epoch) { item.result.version = saved.version; item.savedText = text; item.structuredDirty = snapshot !== structure(); item.dirty = item.text !== text || item.structuredDirty; notice.value = '校对结果已保存至服务器。'; } }
    catch (cause) { if (active()) error.value = message(cause); }
  }
  function clear() { epoch++; batchStop = true; controllers.forEach(value => value.abort()); controllers.clear(); observing.clear(); items.value.forEach(item => { if (item.previewUrl) ocrPlatform.releasePreview(item.previewUrl); }); items.value = []; currentId.value = ''; history.value = []; historyTotal.value = 0; error.value = ''; notice.value = ''; running.value = false; uploading.value = false; }
  watch(() => user.profile.id, (value, old) => { if (old && value !== old) { invalidated = true; clear(); } });
  const storageChanged = (event: StorageEvent) => { if ((event.key === 'token' || event.key === null) && localStorage.getItem('token') !== ownerToken) { invalidated = true; clear(); } };
  const beforeUnload = (event: BeforeUnloadEvent) => { if (items.value.some(item => item.dirty)) { event.preventDefault(); event.returnValue = ''; } };
  onMounted(() => { void loadCapabilities(); window.addEventListener('beforeunload', beforeUnload); window.addEventListener('storage', storageChanged); });
  onScopeDispose(() => { disposed = true; clear(); window.removeEventListener('beforeunload', beforeUnload); window.removeEventListener('storage', storageChanged); });
  return { items, currentId, current, capabilities, capabilityLoading, serviceError, notice, error, uploading, running, settings, engine, canRecognize, history, historyQuery, historyTotal, historyLoading, historyError, loadCapabilities, chooseMode, chooseEngine, modeAvailable, addFiles, setEdit, editText, itemBusy, removeLocal, start, cancel, stopBatch, loadHistory, openHistory, deleteHistory, saveResult };
}
