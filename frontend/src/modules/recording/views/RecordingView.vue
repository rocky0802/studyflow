<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import AppIcon from '@/shared/components/AppIcon.vue';
import { useRecordingStore } from '../stores/recording.store';
import { recordingApi } from '../api/recording.api';
import type { RecordingDraft, RecordingRecord, RecordingScene } from '../types/recording.types';
import '../styles/recording.css';

const route = useRoute();
const router = useRouter();
const store = useRecordingStore();
const showSetup = ref(false);
const showSettings = ref(false);
const search = ref('');
const selectedId = ref<string | null>(typeof route.params.recordingId === 'string' ? route.params.recordingId : null);
const importInput = ref<HTMLInputElement>();
const player = ref<HTMLAudioElement>();
const waveCanvas = ref<HTMLCanvasElement>();
const playing = ref(false);
const currentTime = ref(0);
const duration = ref(0);
const playbackRate = ref(1);
const autoFollow = ref(true);
const activeTab = ref('摘要');
const toast = ref('');
const setupDraft = ref<RecordingDraft>({ ...store.draft });
const scenes: RecordingScene[] = ['课堂学习', '学术讲座', '科研讨论', '小组学习', '个人学习', '其他场景'];

const selectedRecord = computed(() => store.records.find(item => item.id === selectedId.value) || store.activeRecord || null);
const filteredRecords = computed(() => store.records.filter(item => `${item.title} ${item.course}`.toLowerCase().includes(search.value.trim().toLowerCase())));
const timeText = (ms: number) => { const total = Math.max(0, Math.floor(ms / 1000)); return `${String(Math.floor(total / 60)).padStart(2, '0')}:${String(total % 60).padStart(2, '0')}`; };
const dateText = (date: string) => new Intl.DateTimeFormat('zh-CN', { month: 'short', day: 'numeric', hour: '2-digit', minute: '2-digit' }).format(new Date(date));
const sizeText = (bytes: number) => bytes < 1024 * 1024 ? `${Math.max(1, Math.round(bytes / 1024))} KB` : `${(bytes / 1024 / 1024).toFixed(1)} MB`;
const statusText = (record: RecordingRecord) => record.transcriptionStatus === 'completed' ? '已转写' : record.transcriptionStatus === 'processing' ? '转写中' : record.transcriptionStatus === 'waiting' ? '排队中' : record.transcriptionStatus === 'failed' ? '转写失败' : '待转写';
let waveformFrame = 0;

function notify(message: string) { toast.value = message; window.setTimeout(() => { if (toast.value === message) toast.value = ''; }, 2600); }
function openSetup() { setupDraft.value = { ...store.draft, title: '', course: '' }; showSetup.value = true; }
async function beginRecording() { showSetup.value = false; await store.start(setupDraft.value); if (store.status === 'recording') notify('录音已开始'); }
function selectRecord(record: RecordingRecord) { selectedId.value = record.id; store.activeRecordId = record.id; void store.loadAudio(record.id).then(url => { if (player.value && (url || record.audioUrl)) { player.value.src = url || record.audioUrl || ''; player.value.load(); } }); }
function playRecord(record = selectedRecord.value) { if (!record || !player.value) return; const audio = player.value; if (store.activeAudioUrl && audio.src !== store.activeAudioUrl) { audio.src = store.activeAudioUrl; audio.load(); } void audio.play().then(() => { playing.value = true; }).catch(() => notify('无法播放该音频，请重新导入文件。')); }
function togglePlay() { if (!player.value) return; if (playing.value) player.value.pause(); else void player.value.play(); }
function seek(seconds: number) { if (player.value) player.value.currentTime = Math.max(0, Math.min(duration.value, player.value.currentTime + seconds)); }
function seekToBookmark(ms: number) { if (player.value) { player.value.currentTime = ms / 1000; playRecord(); } }
function addBookmark() { store.addBookmark(); notify('已添加课堂重点'); }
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
function onAudioMeta() { duration.value = player.value?.duration || (selectedRecord.value ? selectedRecord.value.durationMs / 1000 : 0); }
function onAudioTime() { currentTime.value = player.value?.currentTime || 0; }
function onAudioEnded() { playing.value = false; }
function openImport() { importInput.value?.click(); }
function onImport(event: Event) { const file = (event.target as HTMLInputElement).files?.[0]; if (!file) return; const allowed = /^(audio\/(mpeg|wav|x-wav|mp4|aac|flac|ogg|webm)|video\/webm)$/i.test(file.type) || /\.(mp3|wav|m4a|aac|flac|ogg|webm)$/i.test(file.name); if (!allowed) { notify('请选择 MP3、WAV、M4A、AAC、FLAC、OGG 或 WebM 音频文件。'); return; } const record = store.importRecord(file); selectedId.value = record.id; notify('音频已导入，正在同步到服务器并创建转写任务。'); (event.target as HTMLInputElement).value = ''; }
async function removeRecord(record: RecordingRecord) { if (!window.confirm(`删除“${record.title}”？原始音频、转写结果和 AI 内容都会从本机记录中移除。`)) return; await store.remove(record.id); if (selectedId.value === record.id) selectedId.value = null; notify('录音已删除'); }
function downloadRecord(record: RecordingRecord) { if (!store.activeAudioUrl) { notify('正在准备音频，请稍后重试。'); return; } const anchor = document.createElement('a'); anchor.href = store.activeAudioUrl; anchor.download = `${record.title}.${record.mimeType.includes('mp4') ? 'm4a' : record.mimeType.includes('ogg') ? 'ogg' : 'webm'}`; anchor.click(); }
async function exportText(record: RecordingRecord) {
  try {
    const blob = await recordingApi.export(record.id, 'markdown');
    const url = URL.createObjectURL(blob);
    const anchor = document.createElement('a');
    anchor.href = url; anchor.download = `${record.title}.md`; anchor.click();
    URL.revokeObjectURL(url);
  } catch (error) { notify(error instanceof Error ? error.message : '导出失败，请稍后重试。'); }
}
async function transcribeSelected() { const record = selectedRecord.value; if (!record) return; notify('已提交转写任务'); await store.transcribe(record.id); }
async function summarizeSelected() { const record = selectedRecord.value; if (!record) return; if (!record.transcriptText) { notify('请先完成转写'); return; } notify('已提交摘要任务'); await store.summarize(record.id); }

watch(() => route.params.recordingId, id => { selectedId.value = typeof id === 'string' ? id : null; });
watch(() => store.status, status => { if (status === 'completed' && store.activeRecordId) selectedId.value = store.activeRecordId; });
watch(() => store.status, () => { cancelAnimationFrame(waveformFrame); void nextTick(drawWaveform); });
onMounted(async () => { await store.sync(); if (selectedId.value) { const record = store.records.find(item => item.id === selectedId.value); if (record) selectRecord(record); } await nextTick(); drawWaveform(); });
onUnmounted(() => { cancelAnimationFrame(waveformFrame); if (store.activeAudioUrl && !store.isLive) URL.revokeObjectURL(store.activeAudioUrl); });
</script>

<template>
  <div class="recording-page">
    <div v-if="toast" class="recording-toast" role="status">{{ toast }}</div>
    <input ref="importInput" class="sr-only" type="file" accept="audio/*,.m4a" @change="onImport" />
    <header class="recording-heading">
      <div><p class="recording-kicker">学习工具 / 音频工作台</p><h2>智能录音</h2><p>记录每一堂课，让知识自动沉淀。</p></div>
      <div class="heading-actions"><button class="button button-secondary" type="button" @click="openImport"><AppIcon name="upload" :size="16" />导入音频</button><button class="button button-secondary" type="button" @click="showSettings = true"><AppIcon name="settings" :size="16" />录音设置</button><button class="button button-primary" type="button" @click="openSetup"><AppIcon name="plus" :size="17" />新建录音</button></div>
    </header>

    <section class="recording-stats" aria-label="录音统计">
      <article><span class="stat-icon purple"><AppIcon name="mic" :size="17" /></span><div><strong>{{ store.statistics.total }}</strong><small>录音总数</small></div></article>
      <article><span class="stat-icon blue"><AppIcon name="clock" :size="17" /></span><div><strong>{{ timeText(store.statistics.durationMs) }}</strong><small>累计录音时长</small></div></article>
      <article><span class="stat-icon green"><AppIcon name="check" :size="17" /></span><div><strong>{{ store.statistics.transcribed }}</strong><small>已完成转写</small></div></article>
      <article><span class="stat-icon orange"><AppIcon name="sparkles" :size="17" /></span><div><strong>{{ store.statistics.summarized }}</strong><small>已生成 AI 内容</small></div></article>
    </section>

    <section class="recording-workspace">
      <div class="workspace-main">
        <div class="panel workspace-panel">
          <div class="panel-header"><div><span class="live-label" :class="store.status"><i></i>{{ store.status === 'recording' ? '正在录音' : store.status === 'paused' ? '已暂停' : store.status === 'saving' ? '正在保存' : '录音工作台' }}</span><h3>{{ store.activeRecord?.title || '准备开始一段新录音' }}</h3><p>{{ store.activeRecord?.course || '选择课程后，录音会保存在本机并可随时下载。' }}</p></div><button v-if="store.isLive" class="icon-button" type="button" aria-label="清除错误" title="清除错误" @click="store.clearError"><AppIcon name="ellipsis" :size="19" /></button></div>
          <div class="waveform-box"><div class="waveform-grid"></div><canvas ref="waveCanvas" class="wave-canvas" aria-label="实时麦克风波形"></canvas><div class="wave-hint">{{ store.status === 'recording' ? (store.level < 0.02 ? '没有检测到明显声音' : '正在接收麦克风输入') : store.status === 'paused' ? '录音已暂停' : '真实麦克风波形将在录音开始后显示' }}</div></div>
          <div class="workspace-meter"><span>录音时长</span><strong>{{ timeText(store.elapsedMs) }}</strong><span class="meter-value">输入音量 {{ Math.round(store.level * 100) }}%</span></div>
          <p v-if="store.errorMessage" class="error-message"><AppIcon name="info" :size="15" />{{ store.errorMessage }}</p>
          <div class="workspace-controls"><button v-if="store.status === 'idle' || store.status === 'error' || store.status === 'completed'" class="record-button" type="button" @click="openSetup"><span></span>开始录音</button><template v-else><button v-if="store.status === 'recording'" class="button button-secondary" type="button" @click="store.pause"><AppIcon name="stop" :size="15" />暂停</button><button v-if="store.status === 'paused'" class="button button-primary" type="button" @click="store.resume"><AppIcon name="play" :size="15" />继续</button><button class="button button-danger" type="button" @click="store.stop"><AppIcon name="stop" :size="15" />结束录音</button></template><button class="bookmark-button" type="button" :disabled="!store.isLive" @click="addBookmark"><AppIcon name="pin" :size="16" />标记重点</button></div>
          <div class="privacy-note"><AppIcon name="lock" :size="14" />录音仅在你点击开始后申请麦克风权限，音频会先保存在本机。</div>
        </div>

        <div class="panel transcript-panel"><div class="panel-header compact"><div><h3>语音转写</h3><p>{{ selectedRecord?.transcriptText ? '服务端 faster-whisper 转写结果' : store.isLive ? '录音结束后会自动同步并创建转写任务' : '选择一段录音后可发起转写' }}</p></div><button class="button button-secondary" type="button" :disabled="!selectedRecord || selectedRecord.transcriptionStatus === 'waiting' || selectedRecord.transcriptionStatus === 'processing'" @click="transcribeSelected"><AppIcon name="message" :size="15" />{{ selectedRecord?.transcriptionStatus === 'completed' ? '重新转写' : '开始转写' }}</button></div><div v-if="selectedRecord?.transcriptText" style="white-space:pre-wrap;line-height:1.9;font-size:13px;max-height:340px;overflow:auto;padding:14px 18px">{{ selectedRecord.transcriptText }}</div><div v-else class="empty-transcript"><span class="empty-icon"><AppIcon name="message" :size="20" /></span><strong>{{ selectedRecord?.transcriptionStatus === 'processing' || selectedRecord?.transcriptionStatus === 'waiting' ? '正在转写，请稍候' : selectedRecord?.transcriptionStatus === 'failed' ? '转写失败' : store.isLive ? '录音进行中' : '暂无转写内容' }}</strong><p>{{ selectedRecord?.lastError || '录音先保存在本机，结束后自动同步到服务器并生成文字稿。' }}</p></div></div>
      </div>
      <aside class="assistant-panel panel"><div class="assistant-top"><div class="assistant-avatar"><AppIcon name="sparkles" :size="18" /></div><div><h3>AI 课堂助手</h3><p>让每段录音都能转化为学习成果</p></div></div><div class="assistant-lock"><AppIcon name="zap" :size="17" /><div><strong>{{ store.activeRecord?.transcriptText ? '转写已就绪' : '等待转写内容' }}</strong><span>录音结束后自动同步并转写，转写完成即可生成摘要、知识点与复习提纲。</span></div></div><div class="assistant-actions"><button type="button" disabled><AppIcon name="sparkles" :size="15" />课堂摘要</button><button type="button" disabled><AppIcon name="list" :size="15" />核心知识点</button><button type="button" disabled><AppIcon name="note" :size="15" />学习笔记</button><button type="button" disabled><AppIcon name="brain" :size="15" />复习提纲</button></div></aside>
    </section>

    <section class="history-section"><div class="section-heading"><div><h3>录音历史</h3><p>与服务器同步的录音记录</p></div><div class="history-search"><AppIcon name="search" :size="15" /><input v-model="search" type="search" placeholder="搜索录音名称或课程" /></div></div><div v-if="!filteredRecords.length" class="history-empty"><span><AppIcon name="mic" :size="22" /></span><strong>还没有录音</strong><p>点击右上角“新建录音”开始记录你的第一堂课。</p><button class="button button-primary" type="button" @click="openSetup">开始录音</button></div><div v-else class="history-list"><article v-for="record in filteredRecords" :key="record.id" class="history-row" :class="{ selected: selectedId === record.id }" @click="selectRecord(record)"><span class="history-play" @click.stop="selectRecord(record); playRecord(record)"><AppIcon name="play" :size="15" /></span><div class="history-title"><strong>{{ record.title }}</strong><span>{{ record.course || '未设置课程' }} · {{ record.scene }}</span></div><span class="history-duration">{{ record.durationMs ? timeText(record.durationMs) : '—' }}</span><span class="history-status" :class="record.transcriptionStatus">{{ statusText(record) }}</span><span class="history-date">{{ dateText(record.createdAt) }}</span><button class="icon-button row-action" type="button" aria-label="下载录音" title="下载录音" @click.stop="downloadRecord(record)"><AppIcon name="download" :size="16" /></button><button class="icon-button row-action" type="button" aria-label="删除录音" title="删除录音" @click.stop="removeRecord(record)"><AppIcon name="trash" :size="16" /></button></article></div></section>

    <section v-if="selectedRecord" class="detail-panel panel"><div class="detail-head"><div><span class="recording-kicker">当前录音详情</span><h3>{{ selectedRecord.title }}</h3><p>{{ selectedRecord.course || '未设置课程' }} · {{ selectedRecord.scene }} · {{ dateText(selectedRecord.createdAt) }}</p></div><div class="detail-actions"><button class="button button-secondary" type="button" @click="exportText(selectedRecord)"><AppIcon name="download" :size="15" />导出 Markdown</button><button class="button button-secondary" type="button" @click="downloadRecord(selectedRecord)"><AppIcon name="download" :size="15" />下载音频</button></div></div><div class="player-row"><button class="player-skip" type="button" @click="seek(-10)">−10</button><button class="player-play" type="button" :aria-label="playing ? '暂停' : '播放'" @click="togglePlay"><AppIcon :name="playing ? 'stop' : 'play'" :size="17" /></button><button class="player-skip" type="button" @click="seek(10)">+10</button><input v-model="currentTime" class="player-range" type="range" min="0" :max="duration || 1" step="0.1" @input="player && (player.currentTime = currentTime)" /><span class="player-time">{{ timeText(currentTime * 1000) }} / {{ timeText(duration * 1000) }}</span><select v-model.number="playbackRate" class="speed-select" aria-label="播放速度" @change="player && (player.playbackRate = playbackRate)"><option v-for="speed in [0.5, 0.75, 1, 1.25, 1.5, 1.75, 2]" :key="speed" :value="speed">{{ speed }}x</option></select><label class="follow-toggle"><input v-model="autoFollow" type="checkbox" />自动跟随</label></div><audio ref="player" class="sr-only" @loadedmetadata="onAudioMeta" @timeupdate="onAudioTime" @play="playing = true" @pause="playing = false" @ended="onAudioEnded"></audio><div class="detail-content"><div class="bookmark-column"><div class="detail-subhead"><h4>课堂重点</h4><button class="text-button" type="button" @click="addBookmark">+ 添加</button></div><div v-if="!selectedRecord.bookmarks.length" class="small-empty">录音时点击“标记重点”，时间戳会记录在这里。</div><button v-for="bookmark in selectedRecord.bookmarks" :key="bookmark.id" class="bookmark-row" type="button" @click="seekToBookmark(bookmark.timestampMs)"><span>{{ timeText(bookmark.timestampMs) }}</span><strong>{{ bookmark.title }}</strong></button></div><div class="detail-ai"><div class="ai-tabs"><button v-for="tab in ['摘要', '知识点', '课堂笔记', '复习提纲']" :key="tab" type="button" :class="{ active: activeTab === tab }" @click="activeTab = tab">{{ tab }}</button></div><div v-if="selectedRecord.summaryText" style="white-space:pre-wrap;line-height:1.9;font-size:13px;max-height:340px;overflow:auto">{{ selectedRecord.summaryText }}</div><div v-else class="ai-empty"><AppIcon name="sparkles" :size="22" /><strong>{{ selectedRecord.summaryStatus === 'waiting' ? 'AI 正在生成内容' : '尚未生成 AI 内容' }}</strong><p>{{ selectedRecord.lastError || '完成转写后可一键生成摘要、知识点、笔记与复习提纲。' }}</p><button class="button button-secondary" type="button" :disabled="!selectedRecord.transcriptText || selectedRecord.summaryStatus === 'waiting'" @click="summarizeSelected">生成 AI 内容</button></div></div></div></section>

    <div v-if="showSetup" class="modal-backdrop" @click.self="showSetup = false"><section class="recording-modal" role="dialog" aria-modal="true" aria-label="新建录音"><div class="modal-head"><div><h3>新建录音</h3><p>设置本次录音的基本信息</p></div><button class="icon-button" type="button" aria-label="关闭" @click="showSetup = false"><AppIcon name="close" :size="18" /></button></div><label>录音标题<input v-model="setupDraft.title" placeholder="例如：高等数学 · 第十二讲" /></label><label>所属课程<input v-model="setupDraft.course" placeholder="例如：高等数学" /></label><label>录音场景<select v-model="setupDraft.scene"><option v-for="scene in scenes" :key="scene" :value="scene">{{ scene }}</option></select></label><div class="modal-grid"><label>转写语言<select v-model="setupDraft.language"><option>中文</option><option>中文（繁体）</option><option>English</option></select></label><label>输入设备<select disabled><option>系统默认麦克风</option></select></label></div><label class="check-row"><input v-model="setupDraft.realtimeTranscription" type="checkbox" disabled /><span><strong>实时转写</strong><small>等待后端 ASR 服务接入</small></span></label><label class="check-row"><input v-model="setupDraft.autoTranscription" type="checkbox" /><span><strong>录音结束后自动创建转写任务</strong><small>服务接入后生效</small></span></label><label class="check-row"><input v-model="setupDraft.autoSummary" type="checkbox" /><span><strong>转写完成后生成 AI 总结</strong><small>服务接入后生效</small></span></label><p class="modal-note"><AppIcon name="info" :size="14" />开始录音后浏览器会请求麦克风权限，请确认你已获得必要的录音授权。</p><div class="modal-footer"><button class="button button-secondary" type="button" @click="showSetup = false">取消</button><button class="button button-primary" type="button" @click="beginRecording">开始录音</button></div></section></div>
    <div v-if="showSettings" class="modal-backdrop" @click.self="showSettings = false"><section class="recording-modal settings-modal" role="dialog" aria-modal="true" aria-label="录音设置"><div class="modal-head"><div><h3>录音设置</h3><p>浏览器当前可用的本地录音配置</p></div><button class="icon-button" type="button" aria-label="关闭" @click="showSettings = false"><AppIcon name="close" :size="18" /></button></div><div class="setting-row"><span>默认麦克风</span><strong>系统默认设备</strong></div><div class="setting-row"><span>录音质量</span><strong>浏览器最佳可用编码</strong></div><div class="setting-row"><span>回声消除</span><span class="setting-on">已启用</span></div><div class="setting-row"><span>噪声抑制</span><span class="setting-on">已启用</span></div><div class="setting-row"><span>本地临时分片</span><strong>每 10 秒保存到 IndexedDB</strong></div><p class="modal-note"><AppIcon name="info" :size="14" />录音质量由浏览器和设备共同决定，页面不会把请求参数当作实际硬件能力。</p><div class="modal-footer"><button class="button button-primary" type="button" @click="showSettings = false">完成</button></div></section></div>
  </div>
</template>
