<script setup lang="ts">
import { formatBusinessTime } from '../../../shared/utils/businessTime';
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { useRouter } from 'vue-router';
import AppIcon from '@/shared/components/AppIcon.vue';
import WelcomeWeather from '@/modules/chat/components/WelcomeWeather.vue';
import { useUserStore } from '@/modules/auth/stores/user.store';
import { storeToRefs } from 'pinia';
import { apiRequest } from '@/shared/api/client';
import { useProviderStore } from '@/modules/provider/stores/provider.store';
import { useRecordingStore } from '@/modules/recording/stores/recording.store';
import { workspace, type Activity, type Overview, type Suggestion } from '../api/workspace';
import WorkspaceTodos from '../components/WorkspaceTodos.vue';
import WorkspaceTrend from '../components/WorkspaceTrend.vue';
import { duration, message } from '../utils/format';
import { pendingSessionEnd } from '../composables/useLearningSession';
import '../styles/dashboard.css';

const router = useRouter();
const { displayName, profile } = storeToRefs(useUserStore());
const providers = useProviderStore();
const recording = useRecordingStore();
const modelCount = computed(() => providers.available('chat').length);
const bots = ref<{ onlineBots: number; totalBots: number }>();
const botError = ref('');
const data = ref<Overview>();
const stats = computed(() => data.value?.statistics);
const progress = computed(() => data.value?.progress);
function taskCount(value: number | undefined) {
  return value != null && Number.isFinite(value) ? Math.max(0, Math.floor(value)) : 0;
}
const taskTotal = computed(() => taskCount(progress.value?.planned));
const taskCompleted = computed(() => Math.min(taskTotal.value, taskCount(progress.value?.completed)));
const taskPercent = computed(() => taskTotal.value > 0 ? Math.round(taskCompleted.value / taskTotal.value * 100) : 0);
const loadingOverview = ref(false);
const targetPercent = computed(() => progress.value?.targetMinutes
  ? Math.round(progress.value.studySeconds / (progress.value.targetMinutes * 60) * 100) : null);
const advice = ref<Suggestion>();
const loadingAdvice = ref(false);
const adviceError = ref('');
const adviceReadFailed = ref(false);
const addingAction = ref<number>();
const addedActions = ref<number[]>([]);
const actionError = ref('');
const error = ref('');
const activities = ref<Activity[]>([]);
const activityError = ref('');
const more = ref(false);
const fetchingMore = ref(false);
let accountEpoch = 0;
let overviewRequest = 0;
let mounted = false;
const icons = { CHAT: 'message', TRANSCRIPTION: 'mic', TASK_COMPLETE: 'check', NOTE_EDIT: 'note', NOTE_CREATE: 'note', OCR_COMPLETE: 'scan' } as const;
const labels = { AI: '每日学习建议 · AI 生成', RULE: '每日学习建议 · 规则生成', GENERIC: '每日学习建议 · 通用建议', DISABLED: '每日学习建议' };

function localTime(time: string) {
  return formatBusinessTime(time, 'short');
}

async function reload() {
  const epoch = accountEpoch;
  const request = ++overviewRequest;
  const active = () => epoch === accountEpoch && request === overviewRequest;
  error.value = '';
  loadingOverview.value = true;
  try {
    await Promise.race([pendingSessionEnd(), new Promise(resolve => window.setTimeout(resolve, 1000))]);
    if (!active()) return false;
    const next = await workspace.overview();
    if (!active()) return false;
    data.value = next;
    activities.value = data.value.activities;
    more.value = activities.value.length === 5;
    activityError.value = '';
    return true;
  } catch (e) { if (active()) error.value = message(e); return false; }
  finally { if (active()) loadingOverview.value = false; }
}

async function loadMore() {
  if (fetchingMore.value) return;
  const epoch = accountEpoch;
  const current = data.value;
  fetchingMore.value = true;
  try {
    const next = await workspace.activities(activities.value.length);
    if (epoch !== accountEpoch || current !== data.value) return;
    activities.value = [...activities.value, ...next];
    more.value = next.length === 5;
    activityError.value = '';
  } catch (e) { if (epoch === accountEpoch && current === data.value) activityError.value = message(e); }
  finally { if (epoch === accountEpoch) fetchingMore.value = false; }
}

async function loadAdvice(refresh = false) {
  if (loadingAdvice.value || addingAction.value != null) return;
  const epoch = accountEpoch;
  loadingAdvice.value = true;
  adviceError.value = '';
  adviceReadFailed.value = false;
  try {
    const next = await workspace.advice(refresh);
    if (epoch !== accountEpoch) return;
    if (next.generatedAt !== advice.value?.generatedAt) addedActions.value = [];
    advice.value = next;
    actionError.value = '';
  } catch (e) {
    if (epoch !== accountEpoch) return;
    adviceError.value = message(e);
    adviceReadFailed.value = !refresh;
  } finally { if (epoch === accountEpoch) loadingAdvice.value = false; }
}

async function addAction(index: number) {
  const current = advice.value;
  if (!current || loadingAdvice.value || addingAction.value != null || addedActions.value.includes(index)) return;
  if (!window.confirm(`将「${current.recommendedActions[index]}」添加为今日学习任务？`)) return;
  const epoch = accountEpoch;
  addingAction.value = index;
  actionError.value = '';
  try {
    await workspace.addAdviceTodo(current.generatedAt, index);
    if (epoch !== accountEpoch) return;
    addedActions.value = [...addedActions.value, index];
    await reload();
  } catch (e) { if (epoch === accountEpoch) actionError.value = message(e); }
  finally { if (epoch === accountEpoch) addingAction.value = undefined; }
}

async function loadBots() {
  const epoch = accountEpoch;
  botError.value = '';
  try {
    const next = await apiRequest<{ onlineBots: number; totalBots: number }>('/bots/statistics');
    if (epoch === accountEpoch) bots.value = next;
  } catch (e) { if (epoch === accountEpoch) botError.value = message(e); }
}

function loadAccount() { void reload(); void loadAdvice(); void loadBots(); }
onMounted(() => { mounted = true; loadAccount(); });
onBeforeUnmount(() => { mounted = false; accountEpoch++; });
watch(() => profile.value.id, () => {
  accountEpoch++;
  data.value = advice.value = bots.value = undefined;
  activities.value = [];
  addedActions.value = [];
  fetchingMore.value = loadingAdvice.value = more.value = adviceReadFailed.value = false;
  loadingOverview.value = false;
  addingAction.value = undefined;
  error.value = adviceError.value = activityError.value = actionError.value = botError.value = '';
  if (mounted && profile.value.id) loadAccount();
}, { flush: 'sync' });

function showTasks() {
  document.querySelector('.dashboard-page .task-panel')?.scrollIntoView({ block: 'center' });
}

function go(path: string) {
  router.push(path);
}
</script>

<template>
  <div class="dashboard-page">
    <section class="dashboard-intro">
      <div>
        <p v-if="data" class="page-kicker">{{ data.welcome.date }} · {{ data.welcome.weekday }}</p>
        <h2>{{ data ? `${data.welcome.greeting}，${displayName}` : '学习工作台' }}</h2>
        <p class="intro-copy">把零散的资料变成清晰的知识，让每一次学习都有收获。</p>
      </div>
    </section>

    <WelcomeWeather />

    <section class="focus-card">
      <div class="focus-copy">
        <span class="focus-label">{{ advice ? labels[advice.status] : '每日学习建议' }}</span>
        <template v-if="advice">
          <h3>{{ advice.title }}</h3>
          <p>{{ advice.content }}</p>
          <details v-if="advice.status !== 'DISABLED'">
            <summary>{{ advice.recommendedContent }} · {{ advice.recommendedMinutes }} 分钟</summary>
            <ol class="suggestion-actions"><li v-for="(action, index) in advice.recommendedActions" :key="index">
              <span>{{ action }}</span>
              <button class="text-button suggestion-add" type="button" :disabled="loadingAdvice || addingAction != null || addedActions.includes(index)" @click="addAction(index)">
                {{ addedActions.includes(index) ? '已添加' : addingAction === index ? '添加中…' : '转为学习任务' }}
              </button>
            </li></ol>
            <small>{{ localTime(advice.generatedAt) }} · {{ advice.sources.join('、') || '通用建议' }}</small>
          </details>
        </template>
        <p v-if="adviceError" role="alert">{{ advice ? '未更新建议。' : '' }}{{ adviceError }}</p>
        <p v-if="actionError" role="alert">{{ actionError }}</p>
        <button class="primary-button" type="button" @click="go('/chat')">开始 AI 对话 <AppIcon name="arrow" :size="16" /></button>
        <button class="text-button" :disabled="loadingAdvice || addingAction != null" @click="loadAdvice(true)">{{ loadingAdvice ? '正在获取建议…' : advice && advice.status !== 'DISABLED' ? '重新生成' : '手动生成' }}</button>
        <button v-if="adviceReadFailed" class="text-button" :disabled="loadingAdvice || addingAction != null" @click="loadAdvice()">重新读取</button>
        <button v-if="advice?.status === 'RULE' || adviceError" class="text-button" type="button" @click="go('/settings?section=models')">检查默认聊天模型</button>
        <div class="focus-learning-actions">
          <button class="text-button" type="button" @click="go('/learning')">查看学习任务</button>
          <button class="text-button" type="button" @click="go('/learning?action=new')">新建学习任务</button>
          <button class="text-button" type="button" @click="go('/learning?action=ai')">AI 生成学习计划</button>
        </div>
      </div>
      <div class="focus-progress" :aria-busy="loadingOverview">
        <div v-if="progress" class="progress-ring" :style="{ '--progress': `${taskPercent}%` }" aria-hidden="true"><span>{{ taskTotal ? `${taskCompleted}/${taskTotal}` : '0' }}</span></div>
        <div class="focus-progress-copy">
          <p v-if="loadingOverview" role="status">正在获取今日进度…</p>
          <p v-if="error" role="alert">{{ progress ? '更新失败，显示上次数据。' : '今日进度获取失败。' }} <button class="text-button" @click="reload">重试</button></p>
          <template v-if="progress">
            <p>{{ !taskTotal ? '今日暂无学习任务' : taskCompleted === taskTotal ? '今日任务已完成' : '今日任务完成进度' }}</p>
            <small v-if="taskTotal">{{ taskCompleted }}/{{ taskTotal }} 项 · {{ taskPercent }}%</small>
            <small class="study-target">今日学习 {{ duration(progress.studySeconds) }}<template v-if="targetPercent != null"> / 目标 {{ progress.targetMinutes }} 分钟（{{ targetPercent }}%）</template></small>
            <progress v-if="targetPercent != null" aria-label="每日学习时长进度" :value="Math.min(targetPercent, 100)" max="100" />
          </template>
        </div>
      </div>
    </section>

    <section class="quick-section">
      <div class="section-heading"><div><h3>快捷开始</h3><p>选择一个入口，继续你的学习流程</p></div></div>
      <div class="quick-grid">
        <button class="quick-card" type="button" @click="go('/chat')"><span class="quick-icon purple"><AppIcon name="message" :size="19" /></span><span><strong>新建 AI 对话</strong><small>向 AI 提问和梳理知识</small></span><AppIcon name="arrow" :size="16" /></button>
        <button class="quick-card" type="button" @click="go('/knowledge')"><span class="quick-icon blue"><AppIcon name="file" :size="19" /></span><span><strong>上传学习资料</strong><small>PDF 文档加入知识库</small></span><AppIcon name="arrow" :size="16" /></button>
        <button class="quick-card" type="button" @click="go('/recording')"><span class="quick-icon orange"><AppIcon name="mic" :size="19" /></span><span><strong>开始课堂录音</strong><small>记录并整理课堂内容</small></span><AppIcon name="arrow" :size="16" /></button>
        <button class="quick-card" type="button" @click="go('/ocr')"><span class="quick-icon green"><AppIcon name="scan" :size="19" /></span><span><strong>识别图片文字</strong><small>提取板书和题目内容</small></span><AppIcon name="arrow" :size="16" /></button>
      </div>
    </section>

    <p v-if="error" role="alert">{{ data ? '刷新失败，当前显示上次数据。' : '' }}{{ error }} <button class="text-button" @click="reload">重试</button></p>
    <p v-else-if="!data" role="status">正在加载学习记录…</p>
    <section v-if="stats" class="metric-grid">
      <article class="metric-card"><span class="metric-icon blue"><AppIcon name="clock" :size="18" /></span><div>
        <small>本周学习时长（周一起）</small><strong>{{ duration(stats.weekSeconds) }}</strong>
        <em>{{ stats.changePercent == null ? '上周同期暂无时长' : `较上周同期 ${stats.changePercent > 0 ? '+' : ''}${stats.changePercent}%` }}</em>
        <em>本月 {{ duration(stats.monthSeconds) }} · 累计 {{ duration(stats.totalSeconds) }}</em>
      </div></article>
      <article class="metric-card"><span class="metric-icon purple"><AppIcon name="book" :size="18" /></span><div>
        <small>知识库文档</small><strong>{{ stats.documents.total }}<span>份</span></strong>
        <em :title="`已解析 ${stats.documents.parsed} · 已索引 ${stats.documents.indexed}`">待处理 {{ stats.documents.pending }} · 失败 {{ stats.documents.failed }}</em>
      </div></article>
      <article class="metric-card"><span class="metric-icon orange"><AppIcon name="check" :size="18" /></span><div>
        <small>本周实际完成</small><strong>{{ stats.weekCompleted }}<span>项</span></strong>
        <em v-if="!stats.weekPlanned">本周暂无计划</em>
        <em v-else>本周计划 {{ stats.weekScheduledCompleted == null ? '' : `${stats.weekScheduledCompleted}/` }}{{ stats.weekPlanned }} 项<template v-if="stats.weekCompletionPercent != null"> · {{ stats.weekCompletionPercent }}%</template></em>
        <em>累计完成 {{ stats.totalCompleted }} 项</em>
      </div></article>
      <article class="metric-card"><span class="metric-icon green"><AppIcon name="play" :size="18" /></span><div>
        <small>连续学习</small><strong>{{ stats.streak }}<span>天</span></strong><em>最长记录 {{ stats.longestStreak }} 天</em>
      </div></article>
    </section>

    <section v-if="data" class="dashboard-columns">
      <WorkspaceTodos :overview="data" :reload="reload" @open-reminder="id => go(`/scheduler?task=${encodeURIComponent(id)}`)" />
      <WorkspaceTrend :week="data.trend" />
    </section>

    <section class="dashboard-columns lower-columns">
      <article class="panel activity-panel">
        <div class="panel-heading"><div><h3>最近学习内容</h3><p>从上次离开的地方继续</p></div></div>
        <p v-if="data && !activities.length" class="intro-copy">暂无学习活动</p>
        <div class="activity-list">
          <button v-for="(item, index) in activities" :key="index" class="activity-row" type="button"
            @click="item.type === 'TASK_COMPLETE' ? showTasks() : go(item.path)">
            <span class="activity-icon" :class="item.type === 'CHAT' ? 'blue' : item.type === 'TASK_COMPLETE' ? 'green' : 'purple'">
              <AppIcon :name="icons[item.type as keyof typeof icons] || 'file'" :size="17" />
            </span>
            <span><strong>{{ item.title || item.summary }}</strong><small>{{ item.summary }} · {{ localTime(item.occurredAt) }}</small></span>
            <AppIcon name="arrow" :size="15" />
          </button>
        </div>
        <p v-if="activityError" role="alert">{{ activityError }}</p>
        <button v-if="more" class="add-task" :disabled="fetchingMore" @click="loadMore">{{ fetchingMore ? '加载中…' : '查看更多' }}</button>
      </article>
      <article class="panel status-panel">
        <div class="panel-heading"><div><h3>服务状态</h3><p>学习工具连接情况</p></div></div>
        <div class="status-row"><span class="status-dot" :class="modelCount && !providers.error ? 'ready' : 'waiting'"></span>
          <span><strong>模型服务</strong><small>{{ providers.error || `已配置 ${modelCount} 个对话模型` }}</small></span><button @click="go('/providers')">去配置</button></div>
        <div class="status-row"><span class="status-dot" :class="bots?.onlineBots ? 'ready' : 'waiting'"></span>
          <span><strong>QQ Bot</strong><small>{{ botError || (bots ? `在线 ${bots.onlineBots}/${bots.totalBots}` : '加载中…') }}</small></span>
          <button v-if="botError" @click="loadBots">重试</button><button v-else @click="go('/bot')">去设置</button></div>
        <div class="status-row"><span class="status-dot" :class="recording.isSupported ? 'ready' : 'waiting'"></span>
          <span><strong>本地录音</strong><small>{{ recording.isSupported ? '浏览器支持录音' : '当前环境不支持录音' }}</small></span></div>
      </article>
    </section>
  </div>
</template>
