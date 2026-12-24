import { computed, ref, shallowRef } from 'vue';
import { defineStore } from 'pinia';
import type { RecordingBookmark, RecordingDraft, RecordingRecord, RecordingStatistics, RecordingStatus } from '../types/recording.types';
import { assembleChunks, deleteAudio, deleteChunks, readAudio, saveAudio, saveChunk } from '../services/audio-storage.service';
import { recordingApi } from '../api/recording.api';

function recordsKey() { return `studyflow.recordings.v1:${sessionStorage.getItem('studyflow.user.id') || 'local'}`; }
const initialDraft: RecordingDraft = { title: '', course: '', scene: '课堂学习', language: '中文', realtimeTranscription: false, autoTranscription: true, autoSummary: true };

function loadRecords(): RecordingRecord[] {
  try { return JSON.parse(localStorage.getItem(recordsKey()) || '[]') as RecordingRecord[]; } catch { return []; }
}
function formatMime() {
  const options = ['audio/webm;codecs=opus', 'audio/webm', 'audio/mp4', 'audio/ogg;codecs=opus'];
  return options.find(type => typeof MediaRecorder !== 'undefined' && MediaRecorder.isTypeSupported(type)) || '';
}

export const useRecordingStore = defineStore('studyflow-recording', () => {
  const records = ref<RecordingRecord[]>(loadRecords());
  const status = ref<RecordingStatus>('idle');
  const draft = ref<RecordingDraft>({ ...initialDraft });
  const activeRecordId = ref<string | null>(null);
  const elapsedMs = ref(0);
  const level = ref(0);
  const errorMessage = ref('');
  const activeAudioUrl = ref('');
  const analyserNode = shallowRef<AnalyserNode | null>(null);
  const isSupported = ref(typeof window !== 'undefined' && !!navigator.mediaDevices && typeof MediaRecorder !== 'undefined');
  let mediaRecorder: MediaRecorder | null = null;
  let stream: MediaStream | null = null;
  let audioContext: AudioContext | null = null;
  let analyser: AnalyserNode | null = null;
  let animationFrame = 0;
  let chunkIndex = 0;
  let chunkWriteQueue = Promise.resolve();
  let finishPromise: Promise<void> | null = null;
  let cancelPendingStart = false;
  let startedAt = 0;
  let pausedAt = 0;
  let accumulatedMs = 0;

  const activeRecord = computed(() => records.value.find(record => record.id === activeRecordId.value));
  const statistics = computed<RecordingStatistics>(() => ({ total: records.value.length, durationMs: records.value.reduce((sum, item) => sum + item.durationMs, 0), transcribed: records.value.filter(item => item.transcriptionStatus === 'completed').length, summarized: records.value.filter(item => item.summaryStatus === 'completed').length }));
  const isLive = computed(() => status.value === 'recording' || status.value === 'paused' || status.value === 'requesting');

  function persist() { localStorage.setItem(recordsKey(), JSON.stringify(records.value)); }
  function resetDraft() { draft.value = { ...initialDraft }; }
  function resetMeter() { cancelAnimationFrame(animationFrame); animationFrame = 0; level.value = 0; }
  function tickMeter() {
    if (!analyser || status.value !== 'recording') return;
    const data = new Uint8Array(analyser.fftSize);
    analyser.getByteTimeDomainData(data);
    let sum = 0;
    for (const sample of data) { const normalized = (sample - 128) / 128; sum += normalized * normalized; }
    level.value = Math.min(1, Math.sqrt(sum / data.length) * 2.8);
    animationFrame = requestAnimationFrame(tickMeter);
  }
  function refreshElapsed() {
    if (status.value === 'recording') elapsedMs.value = accumulatedMs + performance.now() - startedAt;
    if (status.value === 'recording') requestAnimationFrame(refreshElapsed);
  }
  function releaseInput() {
    resetMeter();
    stream?.getTracks().forEach(track => track.stop());
    stream = null;
    audioContext?.close().catch(() => undefined);
    audioContext = null;
    analyser = null; analyserNode.value = null;
  }

  async function start(nextDraft: RecordingDraft = draft.value) {
    if (isLive.value) return;
    cancelPendingStart = false;
    if (!isSupported.value) { status.value = 'error'; errorMessage.value = '此浏览器不支持录音，请使用最新版 Chrome、Edge 或 Safari。'; return; }
    status.value = 'requesting'; errorMessage.value = ''; draft.value = { ...nextDraft };
    try {
      stream = await navigator.mediaDevices.getUserMedia({ audio: { echoCancellation: true, noiseSuppression: true, autoGainControl: true } });
      if (cancelPendingStart) { releaseInput(); status.value = 'idle'; return; }
      if (activeAudioUrl.value) URL.revokeObjectURL(activeAudioUrl.value);
      activeAudioUrl.value = '';
      const mimeType = formatMime();
      if (!mimeType) throw new Error('浏览器没有可用的音频编码格式。');
      const id = crypto.randomUUID();
      const now = new Date().toISOString();
      const record: RecordingRecord = { id, title: draft.value.title.trim() || `未命名录音 ${new Date().toLocaleDateString('zh-CN')}`, course: draft.value.course.trim(), scene: draft.value.scene, durationMs: 0, sizeBytes: 0, createdAt: now, mimeType, bookmarks: [], transcriptionStatus: 'unavailable', summaryStatus: 'unavailable' };
      records.value.unshift(record); persist(); activeRecordId.value = id; chunkIndex = 0; elapsedMs.value = 0; accumulatedMs = 0; pausedAt = 0;
      mediaRecorder = new MediaRecorder(stream, { mimeType });
      chunkWriteQueue = Promise.resolve();
      mediaRecorder.ondataavailable = event => { if (event.data.size) { record.sizeBytes += event.data.size; const index = chunkIndex++; chunkWriteQueue = chunkWriteQueue.then(() => saveChunk(id, index, event.data)).catch(() => { errorMessage.value = '本地存储写入失败，录音数据可能不完整。请检查设备存储空间。'; }); } };
      mediaRecorder.onerror = () => { errorMessage.value = '录音过程中发生设备错误，已保留已录制分片。'; if (mediaRecorder?.state === 'recording' || mediaRecorder?.state === 'paused') void stop(); else status.value = 'error'; };
      mediaRecorder.onstop = async () => { await finishSave(record); };
      stream.getAudioTracks().forEach(track => { track.onended = () => { if (status.value === 'recording' || status.value === 'paused') { errorMessage.value = '麦克风设备已断开，正在保存已录制的音频。'; void stop(); } }; });
      audioContext = new AudioContext(); analyser = audioContext.createAnalyser(); analyser.fftSize = 512; analyserNode.value = analyser; audioContext.createMediaStreamSource(stream).connect(analyser);
      mediaRecorder.start(10000); startedAt = performance.now(); status.value = 'recording'; requestAnimationFrame(refreshElapsed); requestAnimationFrame(tickMeter);
    } catch (error) {
      releaseInput(); status.value = 'error'; errorMessage.value = error instanceof DOMException && error.name === 'NotAllowedError' ? '麦克风权限被拒绝，请在浏览器地址栏中允许麦克风后重试。' : error instanceof Error ? error.message : '无法访问麦克风，请检查设备连接。';
    }
  }
  async function finishSave(record: RecordingRecord) {
    status.value = 'saving'; record.durationMs = Math.max(0, Math.round(elapsedMs.value)); persist();
    try { await chunkWriteQueue; const blob = await assembleChunks(record.id, record.mimeType); await saveAudio(record.id, blob); await deleteChunks(record.id); record.sizeBytes = blob.size; activeAudioUrl.value = URL.createObjectURL(blob); record.audioUrl = activeAudioUrl.value; record.transcriptionStatus = 'unavailable'; persist(); status.value = 'completed'; void publish(record); }
    catch { status.value = 'error'; errorMessage.value = '录音已结束，但本地保存失败。请保持页面打开并重试保存。'; }
    finally { releaseInput(); mediaRecorder = null; }
  }
  function pause() { if (!mediaRecorder || status.value !== 'recording') return; mediaRecorder.pause(); accumulatedMs += performance.now() - startedAt; pausedAt = performance.now(); elapsedMs.value = accumulatedMs; status.value = 'paused'; resetMeter(); }
  function resume() { if (!mediaRecorder || status.value !== 'paused') return; mediaRecorder.resume(); startedAt = performance.now(); status.value = 'recording'; requestAnimationFrame(refreshElapsed); requestAnimationFrame(tickMeter); }
  async function stop() { if (status.value === 'requesting') { cancelPendingStart = true; return; } const recorder = mediaRecorder; if (!recorder || (status.value !== 'recording' && status.value !== 'paused')) return; if (status.value === 'recording') accumulatedMs += performance.now() - startedAt; elapsedMs.value = accumulatedMs; finishPromise = new Promise(resolve => { const onStop = recorder.onstop; recorder.onstop = async event => { if (typeof onStop === 'function') await onStop.call(recorder, event); resolve(); }; }); recorder.stop(); await finishPromise; finishPromise = null; }
  function addBookmark(title = '课堂重点', type = '课堂重点', remark = '') { const record = activeRecord.value; if (!record) return; const bookmark: RecordingBookmark = { id: crypto.randomUUID(), timestampMs: Math.round(elapsedMs.value), title, type, remark, createdAt: new Date().toISOString() }; record.bookmarks.push(bookmark); persist(); void recordingApi.update(record.id, { bookmarks: record.bookmarks }).catch(() => undefined); }
  async function loadAudio(id: string) { let blob = await readAudio(id); if (!blob) { try { blob = await recordingApi.audio(id); await saveAudio(id, blob); } catch { return ''; } } if (activeAudioUrl.value) URL.revokeObjectURL(activeAudioUrl.value); activeAudioUrl.value = URL.createObjectURL(blob); return activeAudioUrl.value; }
  async function remove(id: string) { await deleteAudio(id).catch(() => undefined); void recordingApi.remove(id).catch(() => undefined); records.value = records.value.filter(record => record.id !== id); if (activeRecordId.value === id) { activeRecordId.value = null; if (activeAudioUrl.value) URL.revokeObjectURL(activeAudioUrl.value); activeAudioUrl.value = ''; } persist(); }
  function importRecord(file: File, metadata: Partial<RecordingDraft> = {}) { const id = crypto.randomUUID(); const mimeType = file.type || 'audio/mpeg'; const audioUrl = URL.createObjectURL(file); const record: RecordingRecord = { id, title: metadata.title || file.name.replace(/\.[^.]+$/, ''), course: metadata.course || '', scene: metadata.scene || '个人学习', durationMs: 0, sizeBytes: file.size, createdAt: new Date().toISOString(), mimeType, bookmarks: [], audioUrl, transcriptionStatus: 'unavailable', summaryStatus: 'unavailable' }; records.value.unshift(record); persist(); void saveAudio(id, file).then(() => publish(record)); const probe = new Audio(audioUrl); probe.onloadedmetadata = () => { if (Number.isFinite(probe.duration)) { record.durationMs = Math.round(probe.duration * 1000); persist(); } }; activeAudioUrl.value = audioUrl; return record; }
  function byId(id: string) { return records.value.find(item => item.id === id) || null; }
  function patchRecord(next: RecordingRecord) { records.value = records.value.map(item => item.id === next.id ? { ...item, ...next } : item); persist(); }
  async function sync() {
    try {
      const remote = await recordingApi.list();
      const known = new Set(remote.map(item => item.id));
      const merged = remote.slice();
      for (const item of records.value) if (!known.has(item.id)) { merged.push(item); void publish(item); }
      records.value = merged.sort((a, b) => b.createdAt.localeCompare(a.createdAt));
      persist();
      remote.filter(item => item.transcriptionStatus === 'waiting' || item.transcriptionStatus === 'processing' || item.summaryStatus === 'waiting').forEach(item => void poll(item.id));
    } catch { /* 服务器不可达时保留本地缓存，录音功能本身不受影响 */ }
  }
  async function publish(record: RecordingRecord) {
    try {
      const created = await recordingApi.create({ id: record.id, title: record.title, course: record.course, scene: record.scene, language: record.language || '中文', durationMs: record.durationMs, sizeBytes: record.sizeBytes, mimeType: record.mimeType, bookmarks: record.bookmarks });
      patchRecord({ ...record, ...created });
      const blob = await readAudio(record.id);
      if (!blob) return;
      const uploaded = await recordingApi.upload(record.id, blob);
      patchRecord({ ...record, ...uploaded, transcriptionStatus: uploaded.transcriptionStatus });
      if (draft.value.autoTranscription !== false) void transcribe(record.id);
    } catch (error) { errorMessage.value = error instanceof Error ? `录音已保存在本机，同步到服务器失败：${error.message}` : '录音同步到服务器失败，已保留本机副本。'; }
  }
  async function transcribe(id: string) {
    const record = byId(id); if (!record) return;
    patchRecord({ ...record, transcriptionStatus: 'waiting' });
    try { patchRecord(await recordingApi.transcribe(id, record.language || '中文')); void poll(id); }
    catch (error) { patchRecord({ ...record, transcriptionStatus: 'failed', lastError: error instanceof Error ? error.message : '转写任务创建失败' }); }
  }
  async function summarize(id: string) {
    const record = byId(id); if (!record) return;
    patchRecord({ ...record, summaryStatus: 'waiting' });
    try { patchRecord(await recordingApi.summarize(id)); void poll(id); }
    catch (error) { patchRecord({ ...record, summaryStatus: 'failed', lastError: error instanceof Error ? error.message : '摘要任务创建失败' }); }
  }
  async function poll(id: string) {
    for (let attempt = 0; attempt < 120; attempt++) {
      await new Promise(resolve => setTimeout(resolve, 5000));
      try { patchRecord(await recordingApi.detail(id)); } catch { return; }
      const current = byId(id);
      if (!current) return;
      const busy = current.transcriptionStatus === 'waiting' || current.transcriptionStatus === 'processing' || current.summaryStatus === 'waiting';
      if (!busy) return;
    }
  }
  function clearError() { if (status.value === 'error') status.value = 'idle'; errorMessage.value = ''; }
  return { records, status, draft, activeRecordId, elapsedMs, level, errorMessage, activeAudioUrl, analyserNode, isSupported, activeRecord, statistics, isLive, persist, resetDraft, start, pause, resume, stop, addBookmark, loadAudio, remove, importRecord, clearError, sync, publish, transcribe, summarize, poll };
});
