import { computed, onActivated, onMounted, onScopeDispose, reactive, ref, watch } from 'vue';
import { useUserStore } from '@/modules/auth/stores/user.store';
import { useProviderStore } from '@/modules/provider/stores/provider.store';
import { ApiError } from '@/shared/api/client';
import { ocrApi } from '../api/ocr.api';
import { imageLimits, ocrPlatform } from '../utils/image.utils';
import { isTerminal } from '../types/ocr.types';
import type { OcrCapabilities, OcrHistoryQuery, OcrImageEdit, OcrItem, OcrSettings, OcrTask } from '../types/ocr.types';

export function useOcrWorkspace() {
  const user = useUserStore();
  const providers = useProviderStore();
  const items = ref<OcrItem[]>([]); const currentId = ref('');
  const current = computed(() => items.value.find(item => item.localId === currentId.value));
  const capabilities = ref<OcrCapabilities>(); const capabilityLoading = ref(false); const serviceError = ref('');
  const notice = ref(''); const error = ref(''); const uploading = ref(false); const running = ref(false);
  const settings = reactive<OcrSettings>({ mode: 'GENERAL', engineId: '', language: 'auto', options: [], range: 'IMAGE' });
  const engine = computed(() => capabilities.value?.engines.find(item => item.id === settings.engineId));
  const engineLanguages = computed(() => engine.value?.supportedLanguages.length ? engine.value.supportedLanguages : ['auto']);
  const testing = ref(false);
  const verification = computed(() => !engine.value?.supportedModes.includes(settings.mode) ? 'UNSUPPORTED'
    : testing.value ? 'TESTING' : engine.value.verification?.[settings.mode]?.[settings.language] ?? 'UNVERIFIED');
  const canRecognize = computed(() => Boolean(!capabilityLoading.value && engine.value?.available && engine.value.revision
    && !['TESTING', 'UNSUPPORTED'].includes(verification.value) && engineLanguages.value.includes(settings.language)));
  const history = ref<OcrTask[]>([]); const historyTotal = ref(0); const historyLoading = ref(false); const historyError = ref('');
  const historyQuery = reactive<OcrHistoryQuery>({ keyword: '', mode: '', engineId: '', status: '', date: '', page: 1 });
  const controllers = new Set<AbortController>(); const cancelRequested = new Set<string>();
  const observing = new Set<string>();
  const generations = new WeakMap<OcrItem, number>();
  const canceling = new Set<string>();
  const submissions = new Map<string, {
    settings: OcrSettings; destination?: string; edit: OcrImageEdit; uploadKey: string; submitKey: string; file?: File; fileId?: string;
  }>();
  const retryKeys = new Map<string, string>();
  let disposed = false, batchStop = false, historySequence = 0, invalidated = false;
  const ownerToken = localStorage.getItem('token');
  const active = () => !disposed && !invalidated && localStorage.getItem('token') === ownerToken;
  const generation = (item: OcrItem) => generations.get(item) ?? 0;
  const invalidate = (item: OcrItem) => generations.set(item, generation(item) + 1);
  const watching = (item: OcrItem, id: string, version: number) =>
    active() && items.value.includes(item) && item.task.id === id && generation(item) === version;
  const controller = () => { const value = new AbortController(); controllers.add(value); return value; };
  const message = (cause: unknown) => cause instanceof Error ? cause.message : '请求未完成，请检查网络后重试。';
  const lastEngineKey = () => user.profile.id ? `studyflow:ocr:last-engine:${user.profile.id}` : '';
  const lastEngine = () => { const key = lastEngineKey(); return key ? localStorage.getItem(key) : null; };
  const rememberEngine = (id: string) => { const key = lastEngineKey(); if (key && id) localStorage.setItem(key, id); };
  let refreshQueued = false;
  function refreshCapabilities() {
    if (!active()) return;
    if (capabilityLoading.value) refreshQueued = true;
    else void loadCapabilities();
  }
  async function loadCapabilities() {
    if (capabilityLoading.value) return;
    const abort = controller(); capabilityLoading.value = true; serviceError.value = '';
    try {
      const value = await ocrApi.capabilities(abort.signal);
      if (!active()) return;
      if (!value || !Array.isArray(value.engines) || !Array.isArray(value.languages)) throw new Error('OCR 能力接口返回格式不正确。');
      capabilities.value = value;
      if (!settings.engineId) {
        const candidates = value.engines.filter(item => item.available && item.supportedModes.includes(settings.mode));
        settings.engineId = (candidates.find(item => item.id === lastEngine())
          ?? candidates.find(item => item.id === value.defaultEngineId) ?? candidates[0])?.id || '';
      }
      chooseEngine();
      if (!value.available) serviceError.value = value.unavailableReason || '尚无可用的 OCR 引擎，请前往模型服务检查配置。';
      if (value.history) void loadHistory();
    } catch (cause) {
      if (active()) { capabilities.value = undefined; serviceError.value = cause instanceof ApiError && [404, 405, 501].includes(cause.status) ? 'OCR 服务尚未接入，图片可在本地预览和编辑，暂时无法真实识别。' : message(cause); }
    } finally {
      controllers.delete(abort);
      if (active()) {
        capabilityLoading.value = false;
        if (refreshQueued) { refreshQueued = false; void loadCapabilities(); }
      }
    }
  }
  function chooseMode(mode: OcrSettings['mode']) {
    settings.mode = mode;
    chooseEngine();
  }
  function chooseEngine() {
    const languages = engineLanguages.value;
    if (!languages.includes(settings.language)) settings.language = languages[0] || 'auto';
    settings.options = settings.options.filter(option => engine.value?.options?.includes(option));
  }
  const activeProbe = computed(() => {
    const task = engine.value?.latestTest;
    return task && !isTerminal(task.status) ? task : undefined;
  });
  // Resume observation after navigation without resubmitting a billable request.
  watch(activeProbe, (task, _, cleanup) => {
    if (!task) return;
    const abort = controller();
    cleanup(() => { abort.abort(); controllers.delete(abort); });
    void (async () => {
      try {
        while (active() && !abort.signal.aborted) {
          await pause(1000, abort.signal);
          const updated = await ocrApi.task(task.id, abort.signal);
          if (isTerminal(updated.status)) { refreshCapabilities(); break; }
        }
      } catch (cause) {
        if (active() && !abort.signal.aborted) error.value = `检测状态同步失败，请刷新能力：${message(cause)}`;
      }
    })();
  });
  async function testEngine() {
    const target = engine.value;
    if (testing.value || running.value) return;
    if (!target?.available || !target.revision || !target.profile || activeProbe.value
      || settings.mode === 'HANDWRITING' || !target.supportedModes.includes(settings.mode)) return loadCapabilities();
    if (target.thirdParty && !window.confirm(`仅发送服务器生成的测试图至 ${target.providerName} / ${target.name}，不发送个人图片。检测和有限重试可能计费，是否继续？`)) return;
    const abort = controller();
    testing.value = true; error.value = ''; notice.value = '';
    try {
      await ocrApi.test(target.id, target.profile, settings.mode, settings.language, target.revision, crypto.randomUUID(), abort.signal);
    } catch (cause) {
      if (active()) error.value = message(cause);
    } finally {
      controllers.delete(abort); testing.value = false; refreshCapabilities();
    }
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
            task: { id: '', fileName: file.name, fileSize: file.size, mode: settings.mode, engineId: '', language: '', status: 'LOCAL', createdAt: new Date().toISOString() } });
          if (!added) currentId.value = localId; added++;
        } catch (cause) { failures.push(message(cause)); }
      }
      if (active()) { error.value = failures.join('\n'); if (added) notice.value = `已添加 ${added} 张图片，仅在本机预览，尚未上传。`; }
    } finally { if (active()) uploading.value = false; }
  }
  function setEdit(edit: OcrImageEdit) {
    const item = current.value; if (!item || !item.file || itemBusy(item)) return;
    if (item.task.status === 'FAILED') {
      // A retry uses the original server image. A changed region needs a fresh upload instead.
      if (mayStillRun(item) && !window.confirm('上次提交状态未知。修改图片将作为新任务提交，请先核对历史。是否继续？')) return;
      submissions.delete(item.localId); retryKeys.delete(item.localId);
      item.task = { id: '', fileName: item.file.name, fileSize: item.file.size, mode: settings.mode,
        engineId: '', language: '', status: 'LOCAL', createdAt: new Date().toISOString() };
    }
    item.edit = edit; if (item.result) item.stale = true; settings.range = edit.crop ? 'CROP' : 'IMAGE';
  }
  function editText(text: string) { const item = current.value; if (!item || itemBusy(item)) return; item.text = text; item.dirty = Boolean(item.structuredDirty) || text !== (item.savedText ?? item.result?.originalText ?? ''); }
  function itemBusy(item: OcrItem) { return item.task.status !== 'LOCAL' && !isTerminal(item.task.status); }
  const canStartItem = (item: OcrItem) => !item.sample && !itemBusy(item) && Boolean(item.file && canRecognize.value) && item.task.status !== 'FAILED';
  const canRetryItem = (item: OcrItem) => item.task.status === 'FAILED' && Boolean(item.task.id || submissions.has(item.localId) || item.file && canRecognize.value);
  const mayStillRun = (item: OcrItem) => Boolean(submissions.get(item.localId)?.fileId || retryKeys.has(item.localId)
    || item.task.id && itemBusy(item));
  function discardWarning(targets = items.value) {
    const messages = [];
    if (targets.some(item => item.dirty)) messages.push('未保存的校对内容将丢失。');
    if (targets.some(mayStillRun)) messages.push('服务器可能仍在识别，离开或移除不会取消任务。请在历史中查看状态。');
    return messages.join('');
  }
  function removeLocal(item: OcrItem) {
    if (itemBusy(item)) { error.value = '请先取消或等待该任务结束，再移除图片。'; return; }
    if (item.previewUrl) ocrPlatform.releasePreview(item.previewUrl);
    submissions.delete(item.localId); retryKeys.delete(item.localId);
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
  async function follow(item: OcrItem, abort: AbortController, refresh = false) {
    if (observing.has(item.localId)) return;
    const id = item.task.id, version = generation(item);
    const valid = () => !abort.signal.aborted && watching(item, id, version);
    observing.add(item.localId);
    try {
      if (refresh) {
        const latest = await ocrApi.task(id, abort.signal);
        if (!valid()) return;
        item.task = latest;
      }
      let failures = 0;
      while (valid() && !isTerminal(item.task.status)) {
        await pause(Math.min(1200 * 2 ** failures, 12000), abort.signal);
        if (!valid()) return;
        try {
          const task = await ocrApi.task(id, abort.signal); if (!valid()) return;
          item.task = task; failures = 0;
        } catch (cause) {
          if (!valid()) return;
          if (cause instanceof ApiError && [401, 403, 404].includes(cause.status)) throw cause;
          if (++failures >= 5) throw new Error('多次无法同步任务状态，任务可能仍在服务器运行。请通过历史记录重新打开，避免重复提交。');
          notice.value = '任务状态同步中断，正在退避重试…';
        }
      }
      if (valid() && item.task.status === 'COMPLETED') {
        const result = await ocrApi.result(id, abort.signal); if (!valid()) return;
        if (item.dirty) { notice.value = '服务器结果已就绪，当前校对内容未被覆盖；请保存或导出编辑内容后重新打开记录。'; return; }
        item.originalResult = result.originalResult ? structuredClone(result.originalResult) : undefined;
        item.result = result; item.text = result.editedText ?? result.originalText; item.savedText = item.text; item.dirty = false; item.structuredDirty = false; item.stale = false;
        if (!item.text.trim() && !result.tables?.length && !result.formulas?.length && !result.questions?.length) notice.value = '未识别到有效文字，请检查图片清晰度、裁剪区域或更换引擎。';
      }
    } finally { observing.delete(item.localId); }
  }
  async function processItem(item: OcrItem, snapshot: OcrSettings, destination?: string) {
    invalidate(item);
    const abort = controller(); cancelRequested.delete(item.localId);
    const previous = item.task;
    try {
      if (previous.id && previous.status === 'FAILED') {
        const key = retryKeys.get(item.localId) || crypto.randomUUID();
        retryKeys.set(item.localId, key);
        item.task = { ...previous, status: 'UPLOADING' };
        const task = await ocrApi.retry(previous.id, key, abort.signal);
        if (!active()) return;
        item.task = task;
        retryKeys.delete(item.localId);
      } else if (item.file) {
        const edit = { ...item.edit, crop: item.edit.crop ? { ...item.edit.crop } : undefined };
        const pending = submissions.get(item.localId) || {
          edit, destination, settings: { ...snapshot, splitRatio: engine.value?.type === 'LOCAL' ? edit.splitRatio : undefined,
            range: edit.crop ? 'CROP' as const : 'IMAGE' as const },
          uploadKey: crypto.randomUUID(), submitKey: crypto.randomUUID(),
        };
        item.task = { ...previous, id: '', status: 'UPLOADING', errorMessage: undefined, progress: undefined, mode: pending.settings.mode, engineId: pending.settings.engineId, language: pending.settings.language };
        if (!pending.file) {
          pending.file = await ocrPlatform.editedImage(item.file, pending.edit);
          if (pending.file.size > Math.min(imageLimits.maxFileSize, capabilities.value?.maxFileSize || imageLimits.maxFileSize)) throw new Error('编辑后图片超过服务大小限制，请缩小裁剪区域或压缩原图。');
        }
        if (!active()) return;
        if (cancelRequested.has(item.localId)) { item.task.status = 'CANCELED'; return; }
        submissions.set(item.localId, pending);
        if (!pending.fileId) pending.fileId = (await ocrApi.upload(pending.file, pending.uploadKey, abort.signal)).id;
        if (!active()) return;
        if (cancelRequested.has(item.localId)) { item.task.status = 'CANCELED'; submissions.delete(item.localId); return; }
        const task = await ocrApi.create(pending.fileId, pending.settings, pending.submitKey, abort.signal);
        if (!active()) return;
        item.task = task;
        rememberEngine(task.engineId);
        item.resultEdit = pending.edit;
        submissions.delete(item.localId);
      }
      if (!active()) return;
      item.result = undefined; item.originalResult = undefined; item.text = ''; item.savedText = undefined; item.dirty = false; item.structuredDirty = false;
      if (cancelRequested.has(item.localId) && !isTerminal(item.task.status)) await cancel(item);
      await follow(item, abort);
    } catch (cause) {
      if (active() && !abort.signal.aborted) {
        if (cause instanceof ApiError && cause.status >= 400 && cause.status < 500 && ![408, 429].includes(cause.status)) {
          submissions.delete(item.localId);
          retryKeys.delete(item.localId);
        }
        if (item.task.status === 'UPLOADING' && previous.id && previous.status === 'FAILED') item.task = previous;
        if (item.task.id) {
          // Do not claim that a server task failed when only its observation failed.
          error.value = message(cause);
        } else {
          item.task.status = 'FAILED';
          item.task.errorMessage = submissions.get(item.localId)?.fileId
            ? '提交结果未知。请先查阅历史，或重试以使用同一提交标识恢复任务。'
            : message(cause);
        }
      }
    } finally { controllers.delete(abort); cancelRequested.delete(item.localId); }
  }
  async function start(batch = false, failuresOnly = false) {
    if (running.value) return;
    const targets = (batch ? items.value : current.value ? [current.value] : []).filter(item =>
      failuresOnly || !batch && item.task.status === 'FAILED' ? canRetryItem(item) : canStartItem(item) && (!batch || item.task.status === 'LOCAL'));
    if (!targets.length) return;
    if (targets.some(item => item.result) && !window.confirm('重新识别将替换所选图片当前的识别结果及编辑内容，是否继续？')) return;
    const destination = engine.value ? `${engine.value.providerName} / ${engine.value.modelId || engine.value.name}` : undefined;
    const destinations = [...new Set(targets.map(item => {
      if (item.task.id && item.task.status === 'FAILED') return item.task.providerName || item.task.engineName || item.task.engineId;
      const pending = submissions.get(item.localId);
      return pending ? pending.destination : destination;
    }))].filter(Boolean).join('、');
    const uncertain = targets.some(mayStillRun) ? '已有提交结果未知，将沿用原提交标识恢复；若之前未受理，服务器仍可能启动任务。' : '';
    const warning = canRecognize.value && verification.value !== 'VERIFIED' && engine.value?.type !== 'LOCAL' ? '所选模式与语言尚未通过专项验证。' : '';
    if (!window.confirm(`${uncertain}${warning}图片与结果将保存在 StudyFlow 服务器，识别目标：${destinations || '任务原先选择的模型服务'}。是否授权本次识别？`)) return;
    running.value = true; batchStop = false; error.value = ''; notice.value = '';
    const snapshot: OcrSettings = { ...settings, revision: engine.value?.revision, options: [...settings.options] };
    // Serial execution is below every positive backend concurrency limit.
    try { for (const item of targets) { if (!active() || batchStop) break; await processItem(item, snapshot, destination); } }
    finally { if (active()) { running.value = false; if (capabilities.value?.history) void loadHistory(); } }
  }
  async function cancel(item: OcrItem) {
    if (item.task.status === 'LOCAL') { item.task.status = 'CANCELED'; return; }
    if (!item.task.id && submissions.get(item.localId)?.fileId && item.task.status === 'FAILED') {
      error.value = '暂未取得服务器任务 ID，无法确认取消。请从历史打开任务，或使用原提交标识恢复后再取消。';
      return;
    }
    cancelRequested.add(item.localId);
    if (!item.task.id || item.task.status === 'UPLOADING') { notice.value = '已请求停止；若服务器已受理识别，将尝试取消该任务。'; return; }
    if (!capabilities.value?.cancellation) { error.value = '当前引擎不支持服务器任务取消，请等待任务结束。'; return; }
    if (canceling.has(item.localId)) return;
    const id = item.task.id, version = generation(item);
    const abort = controller();
    canceling.add(item.localId);
    try {
      const task = await ocrApi.cancel(id, abort.signal);
      if (watching(item, id, version)) {
        if (task.status === 'CANCELED') invalidate(item);
        item.task = task;
      }
    } catch (cause) { if (watching(item, id, version)) error.value = message(cause); }
    finally { canceling.delete(item.localId); controllers.delete(abort); }
  }
  function stopBatch() { batchStop = true; notice.value = '已停止继续提交批量任务，服务器上运行的任务需要单独取消。'; }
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
        try {
          await Promise.all([follow(existing, abort, true), loadPreview(existing, abort)]);
        }
        catch (cause) { if (active() && !abort.signal.aborted) error.value = message(cause); }
        finally { abort.abort(); controllers.delete(abort); }
      }
      return;
    }
    const item: OcrItem = { localId: crypto.randomUUID(), width: 0, height: 0, edit: { rotation: 0, splitRatio: task.splitRatio }, task: { ...task }, text: '', dirty: false, stale: false };
    items.value.push(item); currentId.value = item.localId;
    const reactiveItem = items.value.find(value => value.localId === item.localId)!;
    const abort = controller(); try { await Promise.all([loadPreview(reactiveItem, abort), follow(reactiveItem, abort)]); } catch (cause) { if (active()) error.value = message(cause); } finally { abort.abort(); controllers.delete(abort); }
  }
  async function loadPreview(item: OcrItem, abort: AbortController) {
    if (item.previewUrl || !item.task.fileId) return;
    const id = item.task.id, version = generation(item);
    try {
      const image = await ocrApi.image(item.task.fileId, abort.signal);
      if (abort.signal.aborted || item.previewUrl || !watching(item, id, version)) return;
      const bitmap = await createImageBitmap(image);
      item.width = bitmap.width; item.height = bitmap.height;
      bitmap.close();
      if (abort.signal.aborted || item.previewUrl || !watching(item, id, version)) return;
      item.previewUrl = URL.createObjectURL(image);
    } catch (cause) { if (active() && !abort.signal.aborted) notice.value = `无法读取来源图片：${message(cause)}`; }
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
    const text = item.text, version = generation(item), id = item.task.id, result = item.result;
    const abort = controller();
    const structure = () => JSON.stringify({ latex: item.result?.latex, formulas: item.result?.formulas, tables: item.result?.tables, questions: item.result?.questions });
    const snapshot = structure();
    try { const saved = await ocrApi.saveResult(id, { editedText: text, version: result.version, latex: result.latex, formulas: result.formulas, tables: result.tables, questions: result.questions }, abort.signal); if (watching(item, id, version) && item.result === result) { result.version = saved.version; item.savedText = text; item.structuredDirty = snapshot !== structure(); item.dirty = item.text !== text || item.structuredDirty; notice.value = '校对结果已保存至服务器。'; } }
    catch (cause) { if (watching(item, id, version)) error.value = message(cause); }
    finally { controllers.delete(abort); }
  }
  function clear() { batchStop = true; controllers.forEach(value => value.abort()); controllers.clear(); observing.clear(); submissions.clear(); retryKeys.clear(); cancelRequested.clear(); canceling.clear(); items.value.forEach(item => { if (item.previewUrl) ocrPlatform.releasePreview(item.previewUrl); }); items.value = []; currentId.value = ''; history.value = []; historyTotal.value = 0; error.value = ''; notice.value = ''; running.value = false; uploading.value = false; }
  watch(() => user.profile.id, (value, old) => { if (old && value !== old) { invalidated = true; clear(); } });
  const storageChanged = (event: StorageEvent) => { if ((event.key === 'token' || event.key === null) && localStorage.getItem('token') !== ownerToken) { invalidated = true; clear(); } };
  const beforeUnload = (event: BeforeUnloadEvent) => { if (discardWarning()) { event.preventDefault(); event.returnValue = ''; } };
  watch(() => [providers.models, providers.providers, providers.defaults], refreshCapabilities);
  onMounted(() => { void loadCapabilities(); window.addEventListener('focus', refreshCapabilities); window.addEventListener('beforeunload', beforeUnload); window.addEventListener('storage', storageChanged); });
  onActivated(refreshCapabilities);
  onScopeDispose(() => { disposed = true; clear(); window.removeEventListener('focus', refreshCapabilities); window.removeEventListener('beforeunload', beforeUnload); window.removeEventListener('storage', storageChanged); });
  return { testing, activeProbe, testEngine, items, currentId, current, capabilities, capabilityLoading, serviceError, notice, error, uploading, running, settings, engine, engineLanguages, verification, canRecognize, canStartItem, canRetryItem, history, historyQuery, historyTotal, historyLoading, historyError, loadCapabilities, chooseMode, chooseEngine, addFiles, setEdit, editText, itemBusy, removeLocal, discardWarning, start, cancel, stopBatch, loadHistory, openHistory, deleteHistory, saveResult };
}
