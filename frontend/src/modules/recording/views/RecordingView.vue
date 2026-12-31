<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue';
import { onBeforeRouteLeave, useRoute, useRouter } from 'vue-router';
import AppIcon from '@/shared/components/AppIcon.vue';
import { formatBusinessTime } from '@/shared/utils/businessTime';
import { useUserStore } from '@/modules/auth/stores/user.store';
import { recordingApi } from '../api/recording.api';
import { useRecordingStore } from '../stores/recording.store';
import RecordingTranscription from '../components/RecordingTranscription.vue';
import type { RecordingDraft, RecordingRecord, RecordingScene } from '../types/recording.types';
import '../styles/recording.css';

const route = useRoute();
const router = useRouter();
const store = useRecordingStore();
const showSetup = ref(false);
const showSettings = ref(false);
function inputFeature(enabled?: boolean) {
  if (enabled === undefined) return store.isLive ? '设备未报告' : '录音时请求开启';
  return enabled ? '已启用' : '未启用';
}
const search = ref('');
const user = useUserStore();
const locked = computed(() => store.isLive || store.status === 'saving');
const importing = ref(false);
const setupBaseline = ref('');
const setupDirty = computed(() => showSetup.value && JSON.stringify(setupDraft.value) !== setupBaseline.value);
const loading = ref(false);
const importInput = ref<HTMLInputElement>();
const player = ref<HTMLAudioElement>();
const waveCanvas = ref<HTMLCanvasElement>();
const playing = ref(false);
const currentTime = ref(0);
const duration = ref(0);
const playbackRate = ref(1);
const toast = ref('');
const setupDraft = ref<RecordingDraft>({ ...store.draft });
const scenes: RecordingScene[] = ['课堂学习', '学术讲座', '科研讨论', '小组学习', '个人学习', '其他场景'];

const detailId = computed(() => typeof route.params.recordingId === 'string' ? route.params.recordingId : '');
const selectedRecord = computed(() => store.history.find(record => record.id === detailId.value));
const filteredRecords = computed(() => store.history.filter(item => `${item.title} ${item.course}`.toLowerCase().includes(search.value.trim().toLowerCase())));
const timeText = (ms: number) => { const total = Math.max(0, Math.floor(ms / 1000)); return `${String(Math.floor(total / 60)).padStart(2, '0')}:${String(total % 60).padStart(2, '0')}`; };
const dateText = (date: string) => formatBusinessTime(date, 'short');
const sizeText = (bytes: number) => bytes < 1024 * 1024 ? `${Math.max(1, Math.round(bytes / 1024))} KB` : `${(bytes / 1024 / 1024).toFixed(1)} MB`;
const statusText = (r: RecordingRecord) => store.uploading.has(r.id) ? '同步中' : store.uploadErrors[r.id] ? '同步失败' : !store.cloud[r.id] ? '仅本机' : r.taskType ? '处理中' : r.lastError ? '处理失败' : r.hasAiResults ? 'AI 已整理' : r.transcriptionStatus === 'completed' ? '已转写' : '已同步';
let waveformFrame = 0;
let timer = 0, toastTimer = 0, selection = 0, disposed = false, polling = false;

function notify(message: string) { if (disposed) return; toast.value = message; clearTimeout(toastTimer); toastTimer = window.setTimeout(() => toast.value = '', 3200); }
function failure(e: unknown) { notify(e instanceof Error ? e.message : '操作失败，请重试。'); }
function openSetup() {
  if (locked.value || store.recovery || importing.value) return;
  setupDraft.value = { ...store.draft, title: '', course: '', cloudSave:false, autoTranscription:false, autoSummary:false };
  setupBaseline.value = JSON.stringify(setupDraft.value);
  showSetup.value = true;
}
function closeSetup() { if (!setupDirty.value || confirm('确定放弃本次录音设置？')) showSetup.value = false; }
function closeSettings() { showSettings.value = false; }
onBeforeRouteLeave(() => {
  if (store.status === 'saving' || importing.value) { notify('请等待音频保存完成后再离开。'); return false; }
  if (setupDirty.value && !confirm('确定放弃本次录音设置？')) return false;
  if (store.recovery) return confirm('录音尚未保存。切换页面后仍可返回本页恢复，请勿刷新或关闭浏览器。继续？');
  if (store.isLive) return confirm('录音将在后台继续，可通过顶部录音提示返回。继续切换页面？');
});
async function beginRecording() {
  player.value?.pause(); showSetup.value = false;
  await store.start(setupDraft.value);
  if (store.status === 'recording') notify('录音已开始');
}
function releasePlayer() {
  player.value?.pause(); playing.value = false; currentTime.value = duration.value = 0;
  if (store.activeAudioUrl) URL.revokeObjectURL(store.activeAudioUrl);
  store.activeAudioUrl = '';
}
let autoplayId = '';
function selectRecord(record: RecordingRecord, play = false) {
  if (locked.value || disposed) return;
  autoplayId = play ? record.id : '';
  return router.push(`/recording/${record.id}`);
}
async function loadDetail(id: string) {
  if (locked.value || disposed) return;
  const version = ++selection;
  if (store.activeRecordId !== id) releasePlayer();
  store.activeRecordId = id;
  loading.value = true;
  try {
    if (store.cloud[id]) await store.refresh(id);
    if (version !== selection || locked.value) return;
    if (!store.activeAudioUrl) await store.loadAudio(id, () => version === selection && !disposed);
    if (version !== selection || locked.value) return;
    await nextTick();
    if (autoplayId === id) { autoplayId = ''; await player.value?.play(); }
  } catch (e) { if (version === selection) failure(e); }
  finally { if (version === selection) loading.value = false; }
}
function playRecord() { if (player.value) void player.value.play().catch(() => notify('无法播放该音频，请检查格式或重新同步。')); }
function togglePlay() { if (playing.value) player.value?.pause(); else playRecord(); }
function seek(seconds: number) { if (player.value) player.value.currentTime = Math.max(0, Math.min(duration.value, player.value.currentTime + seconds)); }
function seekToBookmark(ms: number) { if (player.value) { player.value.currentTime = ms / 1000; playRecord(); } }
async function addBookmark() {
  try { await store.addBookmark(store.isLive ? store.elapsedMs : currentTime.value * 1000); notify('已添加课堂重点'); }
  catch (e) { failure(e); }
}
function drawWaveform() {
  const canvas = waveCanvas.value;
  if (!canvas) return;
  const context = canvas.getContext('2d');
  if (!context) return;
  const bounds = canvas.getBoundingClientRect();
  const ratio = window.devicePixelRatio || 1;
  canvas.width = Math.max(1, Math.floor(bounds.width * ratio)); canvas.height = Math.max(1, Math.floor(bounds.height * ratio));
  context.scale(ratio, ratio); context.clearRect(0, 0, bounds.width, bounds.height);
  const center = bounds.height / 2; const analyser = store.analyserNode;
  if (analyser && store.status === 'recording') {
    const data = new Uint8Array(analyser.fftSize); analyser.getByteTimeDomainData(data); context.beginPath();
    data.forEach((value, index) => { const x = index / (data.length - 1) * bounds.width; const y = center + ((value - 128) / 128) * (bounds.height * .36); if (index === 0) context.moveTo(x, y); else context.lineTo(x, y); });
    context.strokeStyle = '#6366f1'; context.lineWidth = 2; context.stroke(); waveformFrame = requestAnimationFrame(drawWaveform); return;
  }
  context.beginPath(); context.moveTo(0, center); context.lineTo(bounds.width, center); context.strokeStyle = store.status === 'paused' ? '#d97706' : '#a7b0f7'; context.lineWidth = 2; context.stroke();
}
function onAudioMeta() {
  const audio = player.value;
  if (!audio) return;
  duration.value = Number.isFinite(audio.duration) ? audio.duration : (selectedRecord.value?.durationMs || 0) / 1000;
  audio.playbackRate = playbackRate.value;
}
function onAudioTime() { currentTime.value = player.value?.currentTime || 0; }
function onAudioEnded() { playing.value = false; }
function openImport() { if (!locked.value && !importing.value && !store.recovery) importInput.value?.click(); }
async function onImport(event: Event) {
  const input = event.target as HTMLInputElement;
  const file = input.files?.[0];
  if (!file || locked.value || importing.value || store.recovery) return;
  input.value = '';
  const allowed = /^(audio\/(mpeg|wav|x-wav|mp4|aac|flac|ogg|webm)|video\/webm)$/i.test(file.type) || /\.(mp3|wav|m4a|aac|flac|ogg|webm)$/i.test(file.name);
  if (!allowed) { notify('请选择 MP3、WAV、M4A、AAC、FLAC、OGG 或 WebM 音频文件。'); return; }
  importing.value = true;
  try {
    const record = await store.importRecord(file);
    await selectRecord(record);
    notify('音频已导入本机，可在详情中选择转写模型。');
  } catch (error) {
    notify(error instanceof Error && !(error instanceof DOMException) ? error.message : '音频导入失败，请检查浏览器存储空间。');
  } finally { importing.value = false; }
}
const removing = ref(false);
const transcriptionPanel = ref<InstanceType<typeof RecordingTranscription>>();
async function removeRecord(record: RecordingRecord, scope: 'local' | 'server' | 'both' = 'both') {
  const impact = scope === 'local' ? '删除当前设备的音频副本，服务器已有的副本不受影响。'
    : scope === 'server' ? '删除服务器的音频及转写和 AI 结果，其他设备将无法访问服务器副本。当前设备已有的本机音频不受影响。'
    : '删除本机和服务器上现有的录音副本，以及服务器转写和 AI 结果。';
  if (locked.value || removing.value || !window.confirm(`“${record.title}”：${impact}已保存的笔记和知识库文档会保留。继续？`)) return;
  if (scope !== 'local' && transcriptionPanel.value && !transcriptionPanel.value.discardForDelete()) return;
  removing.value = true;
  try {
    if (!await store.remove(record.id, scope)) return;
    if (detailId.value === record.id && !store.history.some(row => row.id === record.id)) await router.replace('/recording');
    notify('所选录音副本已删除');
  } catch (e) { failure(e); }
  finally { removing.value = false; }
}
async function rename(record: RecordingRecord) {
  const title = window.prompt('录音标题',record.title)?.trim();
  if (!title || title === record.title) return;
  if (title.length > 120) return notify('录音标题最多 120 字');
  try { await store.edit(record.id,{title}); notify('标题已更新'); } catch (e) { failure(e); }
}
function download(blob: Blob, filename: string) {
  const anchor = document.createElement('a'); anchor.href = URL.createObjectURL(blob); anchor.download = filename;
  anchor.click(); window.setTimeout(() => URL.revokeObjectURL(anchor.href),1000);
}
function audioFilename(record: RecordingRecord) {
  const subtype = record.mimeType.split(';')[0].split('/')[1]?.replace(/^x-/, '');
  return `${record.title}.${subtype === 'mpeg' ? 'mp3' : subtype === 'mp4' ? 'm4a' : subtype === 'octet-stream' || !subtype ? 'bin' : subtype}`;
}
async function downloadRecord(record: RecordingRecord) {
  try { download(await store.audioBlob(record.id), audioFilename(record)); } catch (e) { failure(e); }
}
function downloadRecovery() {
  const item = store.recovery;
  if (item) download(item.blob, audioFilename(item.record));
}
async function discardRecovery() {
  if (confirm('这段录音尚未保存。确定丢弃？如需保留，请先下载音频。')) await store.discardRecovery();
}
async function publish(record: RecordingRecord) {
  try { await store.publish(record.id); notify('已同步到 StudyFlow 服务器'); } catch (e) { failure(e); }
}
async function exportText(record: RecordingRecord, format: string) {
  try {
    const text = `# ${record.title}\n\n课程：${record.course || '未设置'}\n场景：${record.scene}\n创建时间：${dateText(record.createdAt)}\n\n${record.bookmarks.map(b => `${timeText(b.timestampMs)} ${b.title}`).join('\n')}`;
    const blob = store.cloud[record.id] ? await recordingApi.export(record.id,format) : new Blob([text], { type:'text/markdown;charset=utf-8' });
    download(blob,`${record.title}.${format}`);
  } catch (e) { failure(e); }
}
async function restore() {
  if (!user.profile.id || disposed) return;
  try { await store.sync(); } catch (e) { failure(e); return; }
  if (disposed || locked.value) return;
  const id = detailId.value;
  if (!id) return;
  if (selectedRecord.value) await loadDetail(id);
}
async function poll() {
  if (polling || store.syncing || document.hidden) return;
  polling = true;
  try {
    for (const r of Object.values(store.cloud)) if (r.taskType && !disposed) await store.refresh(r.id);
  } catch (e) { store.syncError = e instanceof Error ? e.message : '无法更新处理进度'; }
  finally { polling = false; }
}

watch(() => user.profile.id, () => { selection++; releasePlayer(); void restore(); });
watch(detailId, id => {
  selection++;
  if (id && selectedRecord.value) void loadDetail(id);
  else if (id) void restore();
  else { loading.value = false; releasePlayer(); if (!locked.value) store.activeRecordId = null; void nextTick(drawWaveform); }
});
watch(() => store.status, (status, previous) => {
  if (status === 'completed' && previous === 'saving' && store.activeRecordId && !detailId.value) void router.push(`/recording/${store.activeRecordId}`);
});
watch(() => store.status, () => { cancelAnimationFrame(waveformFrame); void nextTick(drawWaveform); });
onMounted(() => { void restore(); drawWaveform(); timer = window.setInterval(poll,3000); });
onUnmounted(() => { disposed = true; selection++; clearInterval(timer); clearTimeout(toastTimer); cancelAnimationFrame(waveformFrame); releasePlayer(); });
</script>

<template>
  <div class="recording-page">
    <div v-if="toast" class="recording-toast" role="status">{{ toast }}</div>
    <input ref="importInput" class="sr-only" type="file" accept="audio/*,.m4a" @change="onImport" />
    <div v-if="store.recovery" class="panel recovery-panel" role="alert">
      <strong>待恢复录音：{{ store.recovery.record.title }}</strong>
      <p>{{ store.errorMessage || '正在将音频保存到本机，请保留此页面。' }}</p>
      <div class="detail-actions">
        <button class="button button-primary" :disabled="locked" @click="store.retrySave">重试保存</button>
        <button class="button button-secondary" @click="downloadRecovery">下载音频</button>
        <button class="button button-danger" :disabled="locked" @click="discardRecovery">丢弃未保存录音</button>
      </div>
    </div>
    <header v-if="!detailId" class="recording-heading">
      <div><p class="recording-kicker">学习工具 / 音频工作台</p><h2>智能录音</h2><p>记录每一堂课，让知识自动沉淀。</p></div>
      <div class="heading-actions"><button class="button button-secondary" type="button" :disabled="locked || importing || !!store.recovery" @click="openImport"><AppIcon name="upload" :size="16" />{{ importing ? '导入中…' : '导入音频' }}</button><button class="button button-secondary" type="button" @click="showSettings = true"><AppIcon name="settings" :size="16" />录音设置</button><button class="button button-primary" type="button" :disabled="locked || importing || !!store.recovery" @click="openSetup"><AppIcon name="plus" :size="17" />新建录音</button></div>
    </header>

    <section v-if="!detailId" class="recording-stats" aria-label="录音统计">
      <article><span class="stat-icon purple"><AppIcon name="mic" :size="17" /></span><div><strong>{{ store.statistics.total }}</strong><small>全部录音</small></div></article>
      <article><span class="stat-icon blue"><AppIcon name="clock" :size="17" /></span><div><strong>{{ timeText(store.statistics.durationMs) }}</strong><small>累计录音时长</small></div></article>
      <article><span class="stat-icon green"><AppIcon name="check" :size="17" /></span><div><strong>{{ store.statistics.transcribed }}</strong><small>已有转写</small></div></article>
      <article><span class="stat-icon orange"><AppIcon name="sparkles" :size="17" /></span><div><strong>{{ store.statistics.summarized }}</strong><small>AI 已整理</small></div></article>
    </section>

    <section v-if="!detailId" class="recording-workspace">
      <div class="workspace-main">
        <div class="panel workspace-panel">
          <div class="panel-header"><div><span class="live-label" :class="store.status"><i></i>{{ store.status === 'recording' ? '正在录音' : store.status === 'paused' ? '已暂停' : store.status === 'saving' ? '正在保存' : store.status === 'requesting' ? '等待麦克风授权' : '录音工作台' }}</span><h3>{{ store.liveRecord?.title || '准备开始一段新录音' }}</h3><p>{{ store.liveRecord?.course || '录音会先保存在本机，可随时下载。' }}</p></div></div>
          <div class="waveform-box"><div class="waveform-grid"></div><canvas ref="waveCanvas" class="wave-canvas" aria-label="实时麦克风波形"></canvas><div class="wave-hint">{{ store.status === 'recording' ? (store.level < 0.02 ? '没有检测到明显声音' : '正在接收麦克风输入') : store.status === 'paused' ? '录音已暂停' : '真实麦克风波形将在录音开始后显示' }}</div></div>
          <div class="workspace-meter"><span>录音时长</span><strong>{{ timeText(store.elapsedMs) }}</strong><span class="meter-value">输入音量 {{ Math.round(store.level * 100) }}%</span></div>
          <p v-if="store.errorMessage && !store.recovery" class="error-message" role="alert"><AppIcon name="info" :size="15" />{{ store.errorMessage }}</p>
          <div class="workspace-controls">
            <button v-if="!locked" class="record-button" type="button" :disabled="!!store.recovery || importing" @click="openSetup"><span></span>开始录音</button>
            <template v-else>
              <button v-if="store.status === 'recording'" class="button button-secondary" type="button" @click="store.pause"><AppIcon name="stop" :size="15" />暂停</button>
              <button v-if="store.status === 'paused'" class="button button-primary" type="button" @click="store.resume"><AppIcon name="play" :size="15" />继续</button>
              <button class="button button-danger" type="button" :disabled="store.status === 'saving'" @click="store.stop"><AppIcon name="stop" :size="15" />{{ store.status === 'saving' ? '保存中…' : store.status === 'requesting' ? '取消启动' : '结束录音' }}</button>
            </template>
            <button class="bookmark-button" type="button" :disabled="store.status !== 'recording' && store.status !== 'paused'" @click="addBookmark"><AppIcon name="pin" :size="16" />标记重点</button>
          </div>
          <div class="privacy-note"><AppIcon name="lock" :size="14" />录音仅在你点击开始后申请麦克风权限，音频会先保存在本机。</div>
        </div>
      </div>
      <aside class="assistant-panel panel"><div class="assistant-top"><div class="assistant-avatar"><AppIcon name="sparkles" :size="18" /></div><div><h3>AI 课堂助手</h3><p>在录音详情中完成语音转写，再生成课堂总结、知识点和学习提纲。不支持实时字幕。</p></div></div><RouterLink to="/providers">配置模型</RouterLink></aside>
    </section>

    <section v-if="!detailId" class="history-section">
      <div class="section-heading">
        <div><h3>录音历史</h3><p>云端与本机合并显示 · {{ store.history.reduce((n,r) => n + r.bookmarks.length, 0) }} 个重点 · {{ store.history.length ? sizeText(store.history.reduce((n,r) => n + r.sizeBytes, 0)) : '0 KB' }}</p></div>
        <button class="button button-secondary" :disabled="store.syncing || locked" @click="restore">{{ store.syncing ? '同步中…' : '同步历史' }}</button>
        <div class="history-search"><AppIcon name="search" :size="15" /><input v-model="search" type="search" placeholder="搜索录音名称或课程" /></div>
      </div>
      <p v-if="store.syncError" role="alert" class="error-message">{{ store.syncError }}，请重新同步。</p>
      <div v-if="!filteredRecords.length" class="history-empty"><span><AppIcon name="mic" :size="22" /></span><strong>{{ store.syncing ? '正在加载录音' : search ? '没有匹配的录音' : store.syncError ? '本机暂无录音' : '还没有录音' }}</strong></div>
      <div v-else class="history-list">
        <article v-for="record in filteredRecords" :key="record.id" class="history-row" :class="{ selected: selectedRecord?.id === record.id }" @click="selectRecord(record)">
          <button class="history-play" :disabled="locked" aria-label="播放录音" @click.stop="selectRecord(record,true)"><AppIcon name="play" :size="15" /></button>
          <div class="history-title"><button type="button" :disabled="locked" @click.stop="selectRecord(record)">{{ record.title }}</button><span>{{ record.course || '未设置课程' }} · {{ record.scene }}</span></div>
          <span class="history-duration">{{ record.durationMs ? timeText(record.durationMs) : '—' }}</span>
          <span class="history-status" :class="record.transcriptionStatus">{{ statusText(record) }}</span><span class="history-date">{{ dateText(record.createdAt) }}</span>
          <button class="icon-button row-action" :disabled="locked" aria-label="下载录音" title="下载录音" @click.stop="downloadRecord(record)"><AppIcon name="download" :size="16" /></button>
          <button class="icon-button row-action" :disabled="locked || store.uploading.has(record.id) || store.syncing" aria-label="删除录音" title="删除录音" @click.stop="removeRecord(record)"><AppIcon name="trash" :size="16" /></button>
        </article>
      </div>
    </section>

    <RouterLink v-if="detailId" class="button button-secondary back-to-recordings" to="/recording">返回录音工作台</RouterLink>
    <p v-if="detailId && !selectedRecord" class="panel detail-panel" role="status">{{ store.syncing ? '正在查找录音…' : store.syncError ? '读取服务器录音失败。' : '未找到该录音，请检查账号或录音是否已删除。' }} <button v-if="store.syncError" class="button" @click="restore">重试</button></p>
    <section v-if="selectedRecord" class="detail-panel panel">
      <div class="detail-head">
        <div><span class="recording-kicker">当前录音详情</span><h3>{{ selectedRecord.title }}</h3><p>{{ selectedRecord.course || '未设置课程' }} · {{ selectedRecord.scene }} · {{ dateText(selectedRecord.createdAt) }}</p></div>
        <div class="detail-actions">
          <button class="button button-secondary" :disabled="store.uploading.has(selectedRecord.id)" @click="rename(selectedRecord)">重命名</button>
          <button v-for="format in (store.cloud[selectedRecord.id] ? ['md','txt','json'] : ['md'])" :key="format" class="button button-secondary" @click="exportText(selectedRecord,format)">导出 {{ format === 'md' ? 'Markdown' : format.toUpperCase() }}</button>
          <button class="button button-secondary" type="button" @click="downloadRecord(selectedRecord)"><AppIcon name="download" :size="15" />下载音频</button>
        </div>
      </div>
      <div class="copy-status" aria-label="音频副本">
        <span>本机：{{ store.owns(selectedRecord.id) ? '已保存' : '无副本' }}</span>
        <span>服务器：{{ store.uploading.has(selectedRecord.id) ? '同步中…' : store.uploadErrors[selectedRecord.id] ? '同步失败' : store.cloud[selectedRecord.id] ? '已同步' : '未同步' }}</span>
        <button v-if="store.owns(selectedRecord.id) && !store.cloud[selectedRecord.id]" class="button button-secondary" :disabled="locked || removing || store.uploading.has(selectedRecord.id)" @click="publish(selectedRecord)">{{ store.uploadErrors[selectedRecord.id] ? '重试同步' : '同步到 StudyFlow 服务器' }}</button>
        <button v-if="store.owns(selectedRecord.id)" class="button button-secondary" :disabled="locked || removing || store.uploading.has(selectedRecord.id)" @click="removeRecord(selectedRecord, 'local')">删除本机副本</button>
        <button v-if="store.cloud[selectedRecord.id]" class="button button-secondary" :disabled="locked || removing || !!selectedRecord.taskType || store.uploading.has(selectedRecord.id)" @click="removeRecord(selectedRecord, 'server')">删除服务器副本</button>
      </div>
      <p v-if="store.uploadErrors[selectedRecord.id] || store.errorMessage && !store.recovery" class="error-message" role="alert">{{ store.uploadErrors[selectedRecord.id] || store.errorMessage }}</p>
      <div class="player-row">
        <button class="player-skip" type="button" @click="seek(-10)">−10</button><button class="player-play" type="button" :aria-label="playing ? '暂停' : '播放'" @click="togglePlay"><AppIcon :name="playing ? 'stop' : 'play'" :size="17" /></button><button class="player-skip" type="button" @click="seek(10)">+10</button>
        <input v-model="currentTime" class="player-range" type="range" min="0" :max="duration || 1" step="0.1" @input="player && (player.currentTime = currentTime)" /><span class="player-time">{{ timeText(currentTime * 1000) }} / {{ timeText(duration * 1000) }}</span>
        <select v-model.number="playbackRate" class="speed-select" aria-label="播放速度" @change="player && (player.playbackRate = playbackRate)"><option v-for="speed in [0.5, 0.75, 1, 1.25, 1.5, 1.75, 2]" :key="speed" :value="speed">{{ speed }}x</option></select>
      </div>
      <p v-if="loading" role="status">正在加载录音…</p>
      <audio ref="player" :src="store.activeAudioUrl || undefined" class="sr-only" @loadedmetadata="onAudioMeta" @timeupdate="onAudioTime" @play="playing = true" @pause="playing = false" @ended="onAudioEnded"></audio>
      <div class="detail-content">
        <details class="bookmark-column">
          <summary>课堂重点（{{ selectedRecord.bookmarks.length }}）</summary>
          <button class="text-button" type="button" @click="addBookmark">+ 添加</button>
          <div v-if="!selectedRecord.bookmarks.length" class="small-empty">录音时点击“标记重点”，时间戳会记录在这里。</div>
          <button v-for="bookmark in selectedRecord.bookmarks" :key="bookmark.id" class="bookmark-row" type="button" @click="seekToBookmark(bookmark.timestampMs)"><span>{{ timeText(bookmark.timestampMs) }}</span><strong>{{ bookmark.title }}</strong></button>
        </details>
        <RecordingTranscription :key="selectedRecord.id" ref="transcriptionPanel" :record="selectedRecord" />
      </div>
    </section>

    <div v-if="showSetup" v-overlay="closeSetup" class="modal-backdrop">
      <section class="recording-modal" role="dialog" aria-modal="true" aria-label="新建录音">
        <div class="modal-head"><div><h3>新建录音</h3><p>设置本次录音的基本信息</p></div><button class="icon-button" type="button" aria-label="关闭" @click="closeSetup"><AppIcon name="close" :size="18" /></button></div>
        <label>录音标题<input v-model="setupDraft.title" placeholder="例如：高等数学 · 第十二讲" /></label>
        <label>所属课程<input v-model="setupDraft.course" placeholder="例如：高等数学" /></label>
        <label>录音场景<select v-model="setupDraft.scene"><option v-for="scene in scenes" :key="scene" :value="scene">{{ scene }}</option></select></label>
        <label>转写语言<select v-model="setupDraft.language"><option value="auto">自动识别</option><option value="zh">中文</option><option value="en">英文</option><option value="yue">粤语</option><option value="ja">日语</option><option value="ko">韩语</option></select></label>
        <label class="check-row"><input v-model="setupDraft.cloudSave" type="checkbox" />录音结束后同步到 StudyFlow 服务器</label>
        <p class="modal-note">默认仅保存在当前设备。开启后，其他设备登录同一账号即可访问已同步的录音。</p>
        <label v-if="setupDraft.cloudSave" class="check-row"><input v-model="setupDraft.autoTranscription" type="checkbox" />使用默认语音模型自动转写</label>
        <label v-if="setupDraft.cloudSave && setupDraft.autoTranscription" class="check-row"><input v-model="setupDraft.autoSummary" type="checkbox" />转写完成后用默认文本模型自动总结</label>
        <p class="modal-note">默认仅保存在本机。自动处理会发送音频或转写给已配置的模型，可能产生费用。单次转写上限 25 MB。</p>
        <p class="modal-note"><AppIcon name="info" :size="14" />开始录音后浏览器会请求麦克风权限，请确认你已获得必要的录音授权。</p>
        <div class="modal-footer"><button class="button button-secondary" type="button" @click="closeSetup">取消</button><button class="button button-primary" type="button" @click="beginRecording">开始录音</button></div>
      </section>
    </div>
    <div v-if="showSettings" v-overlay="closeSettings" class="modal-backdrop">
      <section class="recording-modal settings-modal" role="dialog" aria-modal="true" aria-label="录音设置">
        <div class="modal-head"><div><h3>录音设置</h3><p>浏览器当前可用的本地录音配置</p></div><button class="icon-button" type="button" aria-label="关闭" @click="showSettings = false"><AppIcon name="close" :size="18" /></button></div>
        <div class="setting-row"><span>默认麦克风</span><strong>系统默认设备</strong></div>
        <div class="setting-row"><span>录音质量</span><strong>浏览器最佳可用编码</strong></div>
        <div class="setting-row"><span>回声消除</span><span :class="{ 'setting-on': store.inputSettings?.echoCancellation }">{{ inputFeature(store.inputSettings?.echoCancellation) }}</span></div>
        <div class="setting-row"><span>噪声抑制</span><span :class="{ 'setting-on': store.inputSettings?.noiseSuppression }">{{ inputFeature(store.inputSettings?.noiseSuppression) }}</span></div>
        <div class="setting-row"><span>本地临时分片</span><strong>每 10 秒保存到 IndexedDB</strong></div>
        <p class="modal-note"><AppIcon name="info" :size="14" />录音质量由浏览器和设备共同决定，页面不会把请求参数当作实际硬件能力。</p>
        <div class="modal-footer"><button class="button button-primary" type="button" @click="showSettings = false">完成</button></div>
      </section>
    </div>
  </div>
</template>

<style scoped>
.recording-modal{max-height:90dvh;overflow:auto}
.section-heading,.detail-actions,.assistant-lock{flex-wrap:wrap;gap:8px}
.detail-head>div,.history-title{min-width:0;overflow-wrap:anywhere}
.history-play{border:0;cursor:pointer}
.recording-workspace{grid-template-columns:minmax(0,2.5fr) minmax(13rem,1fr);align-items:start}
.waveform-box{height:clamp(92px,16vh,158px)}
.assistant-panel>a{display:inline-block;margin-top:12px}
.assistant-avatar,.stat-icon{flex-shrink:0}
.history-title button{display:block;max-width:100%;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;border:0;padding:0;background:transparent;color:var(--text);cursor:pointer;text-align:left;font-weight:var(--font-weight-medium)}
.history-row{grid-template-columns:34px minmax(0,1fr) auto auto auto 34px 34px}
.back-to-recordings{margin-bottom:12px;text-decoration:none}
.detail-content{grid-template-columns:minmax(0,1fr);gap:15px}
.bookmark-column,.recovery-panel{padding:14px;background:var(--surface-muted);border-radius:8px}
.bookmark-column summary{cursor:pointer}
.copy-status,.workspace-meter{display:flex;flex-wrap:wrap;align-items:center;gap:10px}
.copy-status{margin-top:12px;color:var(--text-soft)}
.recovery-panel{margin-bottom:16px}
.ai-tabs{flex-wrap:wrap}
.recording-stats{grid-template-columns:repeat(auto-fit,minmax(min(9rem,100%),1fr))}
@media(max-width:1080px){.recording-workspace{grid-template-columns:minmax(0,1fr)}}
@media(max-width:760px){.history-row{grid-template-columns:32px minmax(0,1fr) auto 30px 30px}}
.recording-page button:disabled{cursor:not-allowed;opacity:.55}
@media(max-width:640px){.detail-actions{width:100%}.detail-actions .button{flex:1 1 100px}.history-search{max-width:100%}}
</style>
