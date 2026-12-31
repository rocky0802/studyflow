import { computed, ref, shallowRef, watch } from 'vue';
import { defineStore } from 'pinia';
import { useUserStore } from '@/modules/auth/stores/user.store';
import { businessDate } from '@/shared/utils/businessTime';
import { storageKeys } from '@/shared/constants/storageKeys';
import { recordingApi } from '../api/recording.api';
import type { RecordingBookmark, RecordingDraft, RecordingRecord, RecordingStatistics, RecordingStatus } from '../types/recording.types';
import { deleteAudio, deleteChunks, deleteSavedAudio, readAudio, saveAudio, saveChunk, savedAudioIds } from '../services/audio-storage.service';

function recordsKey(id: string) { return `studyflow.recordings.v1:${id}`; }
const initialDraft: RecordingDraft = { title: '', course: '', scene: '课堂学习', language: 'auto', realtimeTranscription: false, cloudSave: false, autoTranscription: false, autoSummary: false };

export function readRecordingIndex(id: string): RecordingRecord[] {
  const rows: unknown = JSON.parse(localStorage.getItem(recordsKey(id)) ?? '[]');
  if (!Array.isArray(rows) || rows.some(row => typeof row?.id !== 'string' || !row.id || row.id.includes(':'))) {
    throw new Error('本地录音索引无法读取。');
  }
  return rows;
}
function loadRecords(id: string): RecordingRecord[] {
  try { return id ? readRecordingIndex(id) : []; } catch { return []; }
}
function formatMime() {
  const options = ['audio/webm;codecs=opus', 'audio/webm', 'audio/mp4', 'audio/ogg;codecs=opus'];
  return options.find(type => MediaRecorder.isTypeSupported?.(type));
}

const inputErrors: Record<string, string> = {
  NotAllowedError: '麦克风权限被拒绝，请在浏览器地址栏中允许麦克风后重试。',
  NotFoundError: '未检测到可用麦克风，请连接设备或检查系统默认输入。',
  NotReadableError: '麦克风无法读取，可能正在被其他程序独占。请检查系统输入设置，关闭占用程序或重连设备后重试。',
  AbortError: '麦克风启动中断，请检查设备连接后重试。',
  OverconstrainedError: '当前输入设备不满足录音要求，请切换系统默认麦克风。',
  NotSupportedError: '当前浏览器不支持可用的录音编码格式。',
  SecurityError: '浏览器安全设置禁止访问麦克风，请检查站点和系统权限。',
};
type Recovery = { record: RecordingRecord; blob: Blob; draft: RecordingDraft; audioCommitted: boolean };

export const useRecordingStore = defineStore('studyflow-recording', () => {
  const user = useUserStore();
  let owner = user.profile.id;
  let ownerToken = localStorage.getItem(storageKeys.accessToken);
  const records = ref<RecordingRecord[]>(loadRecords(owner));
  const verified = ref(new Set<string>());
  const localRecords = computed(() => records.value.filter(row => verified.value.has(row.id)));
  const status = ref<RecordingStatus>('idle');
  const draft = ref<RecordingDraft>({ ...initialDraft });
  const activeRecordId = ref<string | null>(null);
  const elapsedMs = ref(0);
  const level = ref(0);
  const errorMessage = ref('');
  const activeAudioUrl = ref('');
  const analyserNode = shallowRef<AnalyserNode | null>(null);
  const liveRecord = ref<RecordingRecord>();
  const recoveries = shallowRef<Record<string, Recovery>>({});
  const recovery = computed(() => recoveries.value[user.profile.id]);
  const isSupported = ref(window.isSecureContext && !!navigator.mediaDevices?.getUserMedia && typeof MediaRecorder !== 'undefined');
  let mediaRecorder: MediaRecorder | null = null;
  let stream: MediaStream | null = null;
  const inputSettings = shallowRef<MediaTrackSettings>();
  let audioContext: AudioContext | null = null;
  let analyser: AnalyserNode | null = null;
  let animationFrame = 0;
  let finishPromise: Promise<void> | null = null;
  let inputReleased = Promise.resolve();
  let cancelPendingStart = false;
  let startedAt = 0;
  let accumulatedMs = 0;

  const cloud = ref<Record<string, RecordingRecord>>({});
  const uploadErrors = ref<Record<string, string>>({});
  const uploading = ref(new Set<string>());
  const syncing = ref(false), syncError = ref('');
  let revision = 0;
  let accountEpoch = 0;
  const history = computed(() => [...localRecords.value.filter(r => !cloud.value[r.id]), ...Object.values(cloud.value).filter(row => row.audioUrl)]
    .sort((a,b) => Date.parse(b.createdAt)-Date.parse(a.createdAt)));
  const activeRecord = computed(() => history.value.find(record => record.id === activeRecordId.value));
  const statistics = computed<RecordingStatistics>(() => ({ total: history.value.length, durationMs: history.value.reduce((sum, item) => sum + item.durationMs, 0), transcribed: history.value.filter(item => item.hasTranscript ?? !!(item.transcriptText || item.transcriptionStatus === 'completed')).length, summarized: history.value.filter(item => item.hasAiResults ?? !!(item.summaryText || item.pointsText || item.outlineText || item.summaryStatus === 'completed')).length }));
  const isLive = computed(() => status.value === 'recording' || status.value === 'paused' || status.value === 'requesting');
  watch(() => isLive.value || status.value === 'saving' || Object.keys(recoveries.value).length > 0, dirty => {
    if (dirty) window.addEventListener('beforeunload', warnUnload);
    else window.removeEventListener('beforeunload', warnUnload);
  }, { flush: 'sync' });
  function warnUnload(event: BeforeUnloadEvent) { event.preventDefault(); event.returnValue = ''; }

  async function verifyLocal(id: string) {
    if (!id) return;
    const epoch = accountEpoch;
    try {
      const ids = await savedAudioIds(records.value.map(row => row.id));
      if (epoch === accountEpoch) verified.value = new Set([...verified.value, ...records.value.filter(row => ids.has(row.id)).map(row => row.id)]);
    } catch (e) {
      if (epoch === accountEpoch) errorMessage.value = `无法检查本机录音：${saveError(e)}`;
    }
  }
  void verifyLocal(owner);

  // Finish pending writes against the original index, even if the session changes.
  watch([() => user.profile.id, status], ([id]) => {
    if (id === owner || status.value === 'saving') return;
    if (isLive.value) { void stop(); return; }
    owner = id;
    accountEpoch++;
    ownerToken = localStorage.getItem(storageKeys.accessToken);
    revision++; cloud.value = {}; uploadErrors.value = {}; uploading.value.clear(); syncing.value = false; syncError.value = '';
    for (const row of records.value) if (row.audioUrl) URL.revokeObjectURL(row.audioUrl);
    if (activeAudioUrl.value) URL.revokeObjectURL(activeAudioUrl.value);
    activeAudioUrl.value = errorMessage.value = '';
    activeRecordId.value = null;
    elapsedMs.value = 0;
    resetDraft();
    verified.value = new Set(); records.value = loadRecords(id);
    status.value = recoveries.value[id] ? 'save-failed' : 'idle';
    void verifyLocal(id);
  }, { flush: 'sync' });
  function persist() { if (owner) localStorage.setItem(recordsKey(owner), JSON.stringify(records.value, (key, value) => key === 'audioUrl' ? undefined : value)); }
  function session() {
    const id = owner, token = ownerToken, epoch = accountEpoch;
    function check() {
      if (!id || epoch !== accountEpoch || user.profile.id !== id || !token || token !== localStorage.getItem(storageKeys.accessToken)) throw new Error('登录状态已变化，请重新打开录音页。');
    }
    check(); return check;
  }
  async function sync() {
    if (!owner || syncing.value) return;
    const version = revision, epoch = accountEpoch;
    syncing.value = true; syncError.value = '';
    try {
      const check = session();
      const next: Record<string, RecordingRecord> = {};
      for (let offset = 0;;offset += 100) {
        const page = await recordingApi.list(`limit=100&offset=${offset}`);
        check();
        for (const row of page) next[row.id] = { ...row, detailPending: true };
        if (page.length < 100) break;
      }
      const id = activeRecordId.value;
      if (id && next[id]) next[id] = await recordingApi.detail(id);
      check();
      if (version === revision) {
        cloud.value = next;
        const current = activeRecordId.value;
        if (current && next[current]?.detailPending) await refresh(current);
      }
    } catch (e) { if (epoch === accountEpoch) syncError.value = e instanceof Error ? e.message : '云端同步失败'; }
    finally { if (epoch === accountEpoch) syncing.value = false; }
  }
  async function change(id: string, action: () => Promise<RecordingRecord>) {
    const check = session();
    const row = await action(); check();
    if (!cloud.value[id]) return;
    revision++; cloud.value[id] = row;
  }
  async function refresh(id: string) {
    const check = session(), prev = cloud.value[id];
    const row = await recordingApi.detail(id); check();
    if (prev && prev === cloud.value[id]) cloud.value[id] = row;
  }
  async function publish(id: string, auto = false, summary = false) {
    if (!owns(id) || uploading.value.has(id)) throw new Error('本机音频不可用或正在同步。');
    const check = session();
    const epoch = accountEpoch;
    uploading.value.add(id);
    delete uploadErrors.value[id];
    try {
      const blob = await readAudio(id); check();
      const row = records.value.find(r => r.id === id);
      if (!row || !blob?.size) throw new Error('本机音频不可用');
      const {title, course, scene, language, durationMs, mimeType, bookmarks} = row;
      const saved = await recordingApi.create({id,title,course,scene,language,durationMs,mimeType,bookmarks,sizeBytes:blob.size}); check();
      const uploaded = saved.audioUrl ? saved : await recordingApi.upload(id,blob); check();
      cloud.value[id] = uploaded; revision++;
    } catch (e) {
      check();
      uploadErrors.value[id] = e instanceof Error ? e.message : '同步失败，请重试。';
      throw e;
    } finally { if (epoch === accountEpoch) uploading.value.delete(id); }
    if (auto && !cloud.value[id]?.transcriptText) await change(id, () => recordingApi.transcribe(id,{language: records.value.find(r => r.id === id)?.language,autoSummary:summary}));
  }
  async function edit(id: string, changes: Pick<Partial<RecordingRecord>,'title'|'bookmarks'|'durationMs'>) {
    if (cloud.value[id]) await change(id, () => recordingApi.update(id,changes));
    const local = records.value.find(r => r.id === id);
    if (local) { Object.assign(local, changes); persist(); }
  }
  function resetDraft() { draft.value = { ...initialDraft }; }
  function resetMeter() { cancelAnimationFrame(animationFrame); animationFrame = 0; level.value = 0; }
  function tickMeter() {
    if (status.value !== 'recording') return;
    elapsedMs.value = accumulatedMs + performance.now() - startedAt;
    if (analyser) {
      const data = new Uint8Array(analyser.fftSize);
      analyser.getByteTimeDomainData(data);
      let sum = 0;
      for (const sample of data) { const normalized = (sample - 128) / 128; sum += normalized * normalized; }
      level.value = Math.min(1, Math.sqrt(sum / data.length) * 2.8);
    }
    animationFrame = requestAnimationFrame(tickMeter);
  }
  function releaseInput() {
    resetMeter();
    inputSettings.value = undefined;
    stream?.getTracks().forEach(track => { track.onended = null; track.stop(); });
    stream = null;
    if (audioContext && audioContext.state !== 'closed') inputReleased = audioContext.close().catch(() => undefined);
    audioContext = null;
    analyser = null; analyserNode.value = null;
  }

  async function start(nextDraft: RecordingDraft = draft.value) {
    if (isLive.value || status.value === 'saving' || recovery.value || owner !== user.profile.id) return;
    if (!owner) { errorMessage.value = '请等待账号信息加载完成后再录音。'; status.value = 'error'; return; }
    cancelPendingStart = false;
    if (!isSupported.value) {
      status.value = 'error';
      errorMessage.value = window.isSecureContext ? '此浏览器不支持录音。' : '当前地址不是安全上下文，请使用 HTTPS 或 localhost 录音。';
      return;
    }
    status.value = 'requesting'; errorMessage.value = ''; draft.value = { ...nextDraft };
    try {
      await inputReleased;
      if (cancelPendingStart) { status.value = 'idle'; return; }
      stream = await navigator.mediaDevices.getUserMedia({ audio: { echoCancellation: true, noiseSuppression: true, autoGainControl: true } });
      if (cancelPendingStart) { releaseInput(); status.value = 'idle'; return; }
      inputSettings.value = stream.getAudioTracks()[0]?.getSettings?.();
      if (activeAudioUrl.value) URL.revokeObjectURL(activeAudioUrl.value);
      activeAudioUrl.value = '';
      const mimeType = formatMime();
      const id = crypto.randomUUID();
      const now = new Date().toISOString();
      const recorder = new MediaRecorder(stream, mimeType ? { mimeType } : undefined);
      const record: RecordingRecord = { id, title: draft.value.title.trim() || `未命名录音 ${businessDate(now)}`, course: draft.value.course.trim(), scene: draft.value.scene, durationMs: 0, sizeBytes: 0, createdAt: now, mimeType: recorder.mimeType || mimeType || '', bookmarks: [], transcriptionStatus: 'unavailable', summaryStatus: 'unavailable' };
      record.language = draft.value.language;
      elapsedMs.value = 0; accumulatedMs = 0;
      mediaRecorder = recorder;
      const chunks: Blob[] = [];
      let writes = Promise.resolve();
      let checkpointFailed = false;
      const captureDraft = { ...draft.value };
      recorder.ondataavailable = ({ data }) => {
        if (!data.size) return;
        const index = chunks.push(data) - 1;
        writes = writes.then(() => checkpointFailed ? undefined : saveChunk(id, index, data)).catch(() => {
          checkpointFailed = true;
          errorMessage.value = '本机分片暂存失败；音频仍保留在当前页面，结束后将尝试完整保存。';
        });
      };
      recorder.onerror = () => {
        errorMessage.value = '录音过程中发生设备错误，正在尝试保存已录制分片。';
        void stop();
      };
      stream.getAudioTracks().forEach(track => { track.onended = () => { if (status.value === 'recording' || status.value === 'paused') { errorMessage.value = '麦克风设备已断开，正在保存已录制的音频。'; void stop(); } }; });
      let done!: () => void;
      finishPromise = new Promise<void>(resolve => { done = resolve; });
      recorder.onstop = async () => {
        beginSaving();
        releaseInput();
        mediaRecorder = null;
        liveRecord.value = undefined;
        record.durationMs = Math.round(elapsedMs.value);
        record.mimeType = chunks[0]?.type || recorder.mimeType || record.mimeType || 'application/octet-stream';
        const blob = new Blob(chunks, { type: record.mimeType });
        try {
          await writes;
          if (!blob.size) {
            errorMessage.value = '未采集到有效音频，请检查麦克风输入后重试。';
            status.value = 'error';
            return;
          }
          recoveries.value = { ...recoveries.value, [owner]: { record, blob, draft: captureDraft, audioCommitted: false } };
          await retrySave();
        } finally { finishPromise = null; done(); }
      };
      recorder.start(10000);
      liveRecord.value = record; activeRecordId.value = id; startedAt = performance.now(); status.value = 'recording';
      animationFrame = requestAnimationFrame(tickMeter);
      // Meter initialization is optional; it must not abort a working recorder.
      try {
        audioContext = new AudioContext(); analyser = audioContext.createAnalyser(); analyser.fftSize = 512;
        audioContext.createMediaStreamSource(stream).connect(analyser); analyserNode.value = analyser;
        void audioContext.resume().catch(() => undefined);
      } catch { analyser = null; analyserNode.value = null; }
    } catch (error) {
      mediaRecorder = null; finishPromise = null;
      releaseInput();
      errorMessage.value = error instanceof Error ? inputErrors[error.name] || `无法启动麦克风或录音编码：${error.message}` : '无法访问麦克风，请检查设备连接。';
      status.value = 'error';
    }
  }
  function saveError(error: unknown) {
    if (error instanceof Error && error.name === 'QuotaExceededError') return '浏览器存储空间不足。';
    return error instanceof Error ? error.message : '浏览器未能写入音频。';
  }
  function clearRecovery(id: string) {
    const next = { ...recoveries.value }; delete next[id]; recoveries.value = next;
  }
  let writing = false;
  async function retrySave() {
    const account = owner, item = recoveries.value[account];
    if (!item || writing || account !== user.profile.id && status.value !== 'saving') return;
    writing = true; status.value = 'saving';
    const { record, blob } = item;
    try {
      if (!item.audioCommitted) { await saveAudio(record.id, blob); item.audioCommitted = true; }
      record.sizeBytes = blob.size;
      const updated = [record, ...readRecordingIndex(account).filter(row => row.id !== record.id)];
      localStorage.setItem(recordsKey(account), JSON.stringify(updated));
      records.value = updated; verified.value.add(record.id);
      activeAudioUrl.value = URL.createObjectURL(blob);
      clearRecovery(account);
      errorMessage.value = ''; status.value = 'completed';
      if (owns(record.id) && item.draft.cloudSave) void publish(record.id,item.draft.autoTranscription,item.draft.autoTranscription && item.draft.autoSummary)
        .catch(e => { if (owns(record.id)) errorMessage.value = `本机已保存，云端处理失败：${e.message}`; });
    }
    catch (error) {
      errorMessage.value = `本机保存失败：${saveError(error)} 请保持页面打开，重试保存或下载音频。`;
      status.value = 'save-failed';
    } finally { writing = false; }
  }
  async function discardRecovery() {
    const account = owner, item = recovery.value;
    if (!item || status.value !== 'save-failed' || account !== user.profile.id) return;
    status.value = 'saving';
    try {
      if (item.audioCommitted) await deleteAudio(item.record.id);
      else await deleteChunks(item.record.id);
    } catch { /* The draft was never published to the local index. */ }
    clearRecovery(account); activeRecordId.value = null; status.value = 'idle'; errorMessage.value = '';
  }
  function pause() { if (!mediaRecorder || status.value !== 'recording') return; mediaRecorder.pause(); accumulatedMs += performance.now() - startedAt; elapsedMs.value = accumulatedMs; status.value = 'paused'; resetMeter(); }
  function resume() { if (!mediaRecorder || status.value !== 'paused') return; mediaRecorder.resume(); startedAt = performance.now(); status.value = 'recording'; animationFrame = requestAnimationFrame(tickMeter); }
  function beginSaving() {
    if (status.value === 'recording') accumulatedMs += performance.now() - startedAt;
    elapsedMs.value = accumulatedMs;
    resetMeter();
    status.value = 'saving';
  }
  async function stop() {
    if (status.value === 'requesting') { cancelPendingStart = true; return; }
    const recorder = mediaRecorder, pending = finishPromise;
    if (recorder && (status.value === 'recording' || status.value === 'paused')) {
      beginSaving();
      if (recorder.state !== 'inactive') recorder.stop();
    }
    await pending;
  }
  async function addBookmark(position = elapsedMs.value) {
    const current = liveRecord.value;
    const record = current || activeRecord.value; if (!record) return;
    const bookmark: RecordingBookmark = { id: crypto.randomUUID(), timestampMs: Math.round(position), title:'课堂重点', type:'课堂重点', remark:'', createdAt: new Date().toISOString() };
    if (current) current.bookmarks.push(bookmark);
    else await edit(record.id, { bookmarks: [...record.bookmarks,bookmark] });
  }
  function owns(id: string) { return !!owner && owner === user.profile.id && verified.value.has(id) && records.value.some(row => row.id === id); }
  async function audioBlob(id: string) {
    const check = session();
    let blob = owns(id) ? await readAudio(id).catch(error => { if (!cloud.value[id]) throw error; return undefined; }) : undefined; check();
    if (!blob && cloud.value[id]) blob = await recordingApi.audio(id);
    check(); if (!blob?.size) throw new Error('音频不可用，请重新同步。');
    return blob;
  }
  async function loadAudio(id: string, stillActive = () => true) {
    const blob = await audioBlob(id);
    if (!stillActive() || activeRecordId.value !== id || isLive.value || status.value === 'saving') return '';
    if (activeAudioUrl.value) URL.revokeObjectURL(activeAudioUrl.value);
    activeAudioUrl.value = URL.createObjectURL(blob);
    return activeAudioUrl.value;
  }
  async function remove(id: string, scope: 'local' | 'server' | 'both' = 'both') {
    if (uploading.value.has(id) || isLive.value || status.value === 'saving' || (scope !== 'local' && cloud.value[id]?.taskType)) throw new Error('请等待录音或服务器处理完成后再删除。');
    const check = session();
    if (scope !== 'local' && cloud.value[id]) {
      await recordingApi.remove(id); check();
      delete cloud.value[id]; revision++;
    }
    if (scope !== 'server' && owns(id)) {
      await deleteAudio(id); check();
      verified.value.delete(id);
      records.value = records.value.filter(record => record.id !== id); persist();
    }
    if (activeRecordId.value === id && !cloud.value[id] && !owns(id)) {
      activeRecordId.value = null;
      if (activeAudioUrl.value) URL.revokeObjectURL(activeAudioUrl.value);
      activeAudioUrl.value = '';
    }
    return true;
  }
  async function importRecord(file: File, metadata: Partial<RecordingDraft> = {}) {
    if (!owner || owner !== user.profile.id) throw new Error('请等待账号信息加载完成后再导入。');
    const account = owner;
    if (!file.size) throw new Error('不能导入空文件');
    const id = crypto.randomUUID();
    const ext = file.name.split('.').pop()?.toLowerCase() || '';
    const mimeType = file.type.startsWith('audio/') ? file.type : ({mp3:'audio/mpeg',m4a:'audio/mp4'} as Record<string,string>)[ext] || `audio/${ext}`;
    await saveAudio(id, file);
    if (account !== owner || account !== user.profile.id) {
      await deleteAudio(id);
      throw new Error('账号已变更，已取消导入。');
    }
    const audioUrl = URL.createObjectURL(file);
    const record: RecordingRecord = { id, title: metadata.title || file.name.replace(/\.[^.]+$/, ''), course: metadata.course || '', scene: metadata.scene || '个人学习', durationMs: 0, sizeBytes: file.size, createdAt: new Date().toISOString(), mimeType, bookmarks: [], transcriptionStatus: 'unavailable', summaryStatus: 'unavailable' };
    records.value.unshift(record);
    try { persist(); } catch (error) {
      records.value.shift();
      URL.revokeObjectURL(audioUrl);
      await deleteAudio(id);
      throw error;
    }
    verified.value.add(id);
    const probe = new Audio(audioUrl);
    probe.onloadedmetadata = () => { if (owns(id) && Number.isFinite(probe.duration)) void edit(id, {durationMs:Math.round(probe.duration * 1000)}).catch(e => errorMessage.value = e.message); };
    if (activeAudioUrl.value) URL.revokeObjectURL(activeAudioUrl.value);
    activeRecordId.value = id;
    activeAudioUrl.value = audioUrl;
    return record;
  }
  function clearError() { if (status.value === 'error') status.value = 'idle'; errorMessage.value = ''; }
  async function clearSaved(userId: string, confirmed: Set<string>) {
    if (!userId || userId !== owner || owner !== user.profile.id || userId !== sessionStorage.getItem('studyflow.user.id')) throw new Error('账号已变更，请重新登录。');
    if (isLive.value || status.value === 'saving') throw new Error('请先结束录音并等待保存完成。');
    const ids = readRecordingIndex(userId).map(row => row.id).filter(id => confirmed.has(id));
    const deleted = await deleteSavedAudio(ids);
    if (!deleted.size) return 0;
    // Re-read after the transaction so a newly imported recording is not dropped.
    const remaining = readRecordingIndex(userId).filter(row => !deleted.has(row.id));
    localStorage.setItem(recordsKey(userId), JSON.stringify(remaining));
    if (userId === owner && owner === user.profile.id) {
      for (const id of deleted) verified.value.delete(id);
      for (const row of records.value) {
        if (deleted.has(row.id) && row.audioUrl) URL.revokeObjectURL(row.audioUrl);
      }
      records.value = remaining;
      await verifyLocal(userId);
      if (activeRecordId.value && deleted.has(activeRecordId.value)) {
        activeRecordId.value = null;
        if (activeAudioUrl.value) URL.revokeObjectURL(activeAudioUrl.value);
        activeAudioUrl.value = '';
        if (status.value === 'completed') status.value = 'idle';
      }
    }
    return deleted.size;
  }
  return { records: localRecords, history, cloud, sync, syncing, syncError, publish, uploading, uploadErrors, refresh, change, edit, audioBlob, status, draft, activeRecordId, elapsedMs, level, errorMessage, activeAudioUrl, analyserNode, inputSettings, isSupported, activeRecord, liveRecord, recovery, retrySave, discardRecovery, owns, statistics, isLive, resetDraft, start, pause, resume, stop, addBookmark, loadAudio, remove, clearSaved, importRecord, clearError };
});
