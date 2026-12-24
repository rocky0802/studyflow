<script setup lang="ts">
import { computed, ref } from 'vue';
import { useRouter } from 'vue-router';
import AppIcon from '@/shared/components/AppIcon.vue';
import { useUserStore } from '@/modules/auth/stores/user.store';
import { storeToRefs } from 'pinia';
import '../styles/dashboard.css';

const router = useRouter();
const completedTasks = ref<Set<number>>(new Set([1]));
const { displayName } = storeToRefs(useUserStore());
const greeting = computed(() => {
  const hour = new Date().getHours();
  return hour < 12 ? '早上好' : hour < 18 ? '下午好' : '晚上好';
});
const today = new Intl.DateTimeFormat('zh-CN', { month: 'long', day: 'numeric', weekday: 'long' }).format(new Date());
const tasks = [
  { id: 1, title: '复习数据结构第三章', meta: '今天 10:30 · 学习计划' },
  { id: 2, title: '整理概率论课堂笔记', meta: '今天 14:00 · 学习笔记' },
  { id: 3, title: '完成英语阅读练习', meta: '今天 20:00 · 学习计划' }
];
const activities = [
  { icon: 'file' as const, title: '《软件工程导论》', meta: '知识库 · 2 小时前', tone: 'purple' },
  { icon: 'message' as const, title: '算法复杂度分析', meta: 'AI 对话 · 昨天', tone: 'blue' },
  { icon: 'mic' as const, title: '离散数学课堂录音', meta: '智能录音 · 2 天前', tone: 'orange' }
];

function toggleTask(id: number) {
  const next = new Set(completedTasks.value);
  if (next.has(id)) next.delete(id); else next.add(id);
  completedTasks.value = next;
}

function go(path: string) {
  router.push(path);
}
</script>

<template>
  <div class="dashboard-page">
    <section class="dashboard-intro">
      <div>
        <p class="page-kicker">{{ today }}</p>
        <h2>{{ greeting }}，{{ displayName }}</h2>
        <p class="intro-copy">把零散的资料变成清晰的知识，让每一次学习都有收获。</p>
      </div>
      <span class="demo-indicator">本地演示数据</span>
    </section>

    <section class="focus-card">
      <div class="focus-copy">
        <span class="focus-label">AI 每日学习建议</span>
        <h3>今天适合用一段完整时间，攻克一个重点。</h3>
        <p>建议先复习数据结构第三章，再用 AI 对话梳理复杂度和常见题型。保持专注 45 分钟，你会看到明显进展。</p>
        <button class="primary-button" type="button" @click="go('/chat')">开始 AI 对话 <AppIcon name="arrow" :size="16" /></button>
      </div>
      <div class="focus-progress">
        <div class="progress-ring"><span>68<small>%</small></span></div>
        <p>今日学习进度</p>
        <small>比昨天多 24 分钟</small>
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

    <section class="metric-grid">
      <article class="metric-card"><span class="metric-icon blue"><AppIcon name="clock" :size="18" /></span><div><small>本周学习时长</small><strong>12<span>h</span> 36<span>m</span></strong><em>↑ 18% 较上周</em></div></article>
      <article class="metric-card"><span class="metric-icon purple"><AppIcon name="book" :size="18" /></span><div><small>知识库文档</small><strong>12<span>份</span></strong><em>3 份待处理</em></div></article>
      <article class="metric-card"><span class="metric-icon orange"><AppIcon name="check" :size="18" /></span><div><small>本周完成任务</small><strong>8<span>项</span></strong><em>保持这个节奏</em></div></article>
      <article class="metric-card"><span class="metric-icon green"><AppIcon name="play" :size="18" /></span><div><small>连续学习</small><strong>5<span>天</span></strong><em>最长记录 12 天</em></div></article>
    </section>

    <section class="dashboard-columns">
      <article class="panel task-panel">
        <div class="panel-heading"><div><h3>今日待办</h3><p>完成计划，保持学习节奏</p></div><button class="text-button" type="button" @click="go('/scheduler')">管理计划 <AppIcon name="arrow" :size="14" /></button></div>
        <div class="task-list">
          <label v-for="task in tasks" :key="task.id" class="task-row" :class="{ completed: completedTasks.has(task.id) }"><input type="checkbox" :checked="completedTasks.has(task.id)" @change="toggleTask(task.id)" /><span class="custom-check"><AppIcon v-if="completedTasks.has(task.id)" name="check" :size="13" /></span><span class="task-copy"><strong>{{ task.title }}</strong><small>{{ task.meta }}</small></span></label>
        </div>
        <button class="add-task" type="button" @click="go('/scheduler')"><AppIcon name="plus" :size="15" /> 添加学习任务</button>
      </article>

      <article class="panel trend-panel">
        <div class="panel-heading"><div><h3>学习趋势</h3><p>最近 7 天学习时长</p></div><span class="trend-total">12.6h</span></div>
        <div class="chart-wrap"><div class="chart-labels"><span>4h</span><span>3h</span><span>2h</span><span>1h</span><span>0</span></div><svg class="trend-chart" viewBox="0 0 520 180" preserveAspectRatio="none" role="img" aria-label="最近七天学习时长趋势图"><path class="chart-grid" d="M0 20H520M0 65H520M0 110H520M0 155H520" /><path class="chart-area" d="M0 119 C32 120 46 98 77 110 S122 133 153 94 S202 84 230 102 S276 112 307 76 S350 88 383 54 S425 89 458 55 S490 65 520 26 V180 H0Z" /><path class="chart-line" d="M0 119 C32 120 46 98 77 110 S122 133 153 94 S202 84 230 102 S276 112 307 76 S350 88 383 54 S425 89 458 55 S490 65 520 26" /><circle cx="520" cy="26" r="4" class="chart-dot" /></svg><div class="chart-days"><span>周一</span><span>周二</span><span>周三</span><span>周四</span><span>周五</span><span>周六</span><span>今天</span></div></div>
      </article>
    </section>

    <section class="dashboard-columns lower-columns">
      <article class="panel activity-panel"><div class="panel-heading"><div><h3>最近学习内容</h3><p>从上次离开的地方继续</p></div><button class="text-button" type="button" @click="go('/knowledge')">查看全部 <AppIcon name="arrow" :size="14" /></button></div><div class="activity-list"><button v-for="item in activities" :key="item.title" class="activity-row" type="button" @click="go(item.icon === 'message' ? '/chat' : item.icon === 'mic' ? '/recording' : '/knowledge')"><span class="activity-icon" :class="item.tone"><AppIcon :name="item.icon" :size="17" /></span><span><strong>{{ item.title }}</strong><small>{{ item.meta }}</small></span><AppIcon name="arrow" :size="15" /></button></div></article>
      <article class="panel status-panel"><div class="panel-heading"><div><h3>服务状态</h3><p>学习工具连接情况</p></div></div><div class="status-row"><span class="status-dot waiting"></span><span><strong>模型服务</strong><small>尚未配置模型</small></span><button type="button" @click="go('/providers')">去配置</button></div><div class="status-row"><span class="status-dot waiting"></span><span><strong>QQ Bot</strong><small>等待连接</small></span><button type="button" @click="go('/bot')">去设置</button></div><div class="status-row"><span class="status-dot ready"></span><span><strong>本地功能</strong><small>录音与 OCR 可使用</small></span><em>可用</em></div></article>
    </section>
  </div>
</template>
