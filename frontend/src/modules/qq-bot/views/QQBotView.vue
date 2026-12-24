<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import { useProviderStore } from '@/modules/provider/stores/provider.store';
import BotCard from '../components/BotCard.vue';
import BotCapabilityCard from '../components/BotCapabilityCard.vue';
import BotConfigDrawer from '../components/BotConfigDrawer.vue';
import BotCreateDialog from '../components/BotCreateDialog.vue';
import BotStatistics from '../components/BotStatistics.vue';
import { qqBotMockMode } from '../api/qq-bot.api';
import { useQQBots } from '../composables/useQQBots';
import type { BotCapabilityKey, BotCreatePayload, QQBot } from '../types/qq-bot.types';
import BotMessagesView from './BotMessagesView.vue';
import BotLogsView from './BotLogsView.vue';
import '../styles/qq-bot.css';

type Tab = 'management' | 'capabilities' | 'messages' | 'logs';
const tabs: Array<{ key: Tab; label: string }> = [
  { key: 'management', label: '机器人管理' }, { key: 'capabilities', label: '学习能力' },
  { key: 'messages', label: '消息记录' }, { key: 'logs', label: '运行日志' }
];
const activeTab = ref<Tab>('management');
const createOpen = ref(false);
const configBot = ref<QQBot | null>(null);
const selectedBotId = ref('bot-study-buddy');
const query = ref('');
const statusFilter = ref('all');
const protocolFilter = ref('all');
const { bots, statistics, messages, logs, loading, error, refresh, create, toggle, update, saveCapabilities, remove, clearLogs } = useQQBots();
const providerStore = useProviderStore();
const modelOptions = computed(() => providerStore.models.filter(model => model.enabled && model.types.includes('chat')).flatMap(model => {
  const provider = providerStore.providers.find(item => item.id === model.providerId && item.enabled);
  return provider ? [{ id: model.id, provider: provider.name, name: model.displayName || model.modelId }] : [];
}));
const selectedBot = computed(() => bots.value.find(bot => bot.id === selectedBotId.value) || bots.value[0]);
const filteredBots = computed(() => bots.value.filter(bot =>
  (!query.value || bot.name.toLowerCase().includes(query.value.toLowerCase()) || bot.id.toLowerCase().includes(query.value.toLowerCase())) &&
  (statusFilter.value === 'all' || bot.status === statusFilter.value) &&
  (protocolFilter.value === 'all' || bot.protocol === protocolFilter.value)
));
const capabilities = [
  { key: 'chat', icon: 'message', title: 'AI 智能问答', description: '使用绑定的 AI 模型回答学习问题。', example: '例如：解释一下 Java 中的多态。' },
  { key: 'knowledge', icon: 'database', title: '知识库问答', description: '检索已授权的个人知识库并结合资料回答。', example: '例如：根据我的数据结构资料解释红黑树。' },
  { key: 'summary', icon: 'file', title: '知识点总结', description: '把学习内容整理为结构化、易复习的笔记。', example: '例如：帮我总结这段课堂笔记。' },
  { key: 'quiz', icon: 'brain', title: '智能出题', description: '根据课程或知识点生成复习题。', example: '例如：生成 5 道操作系统选择题。' },
  { key: 'plan', icon: 'list', title: '学习计划', description: '查询学习计划和今天待完成的任务。', example: '例如：查看我今天的学习计划。' },
  { key: 'reminder', icon: 'clock', title: '定时学习提醒', description: '联动定时任务，通过 QQ 发送学习提醒。', example: '例如：每天晚上八点提醒我复习英语。', pending: true },
  { key: 'ocr', icon: 'scan', title: 'OCR 识别', description: '识别图片里的课堂板书和题目内容。', example: '例如：识别这张课堂板书。', pending: true },
  { key: 'notes', icon: 'note', title: '学习笔记', description: '把有价值的问答保存到 StudyFlow 学习笔记。', example: '例如：将刚才的回答保存为学习笔记。', pending: true }
] as const;
onMounted(refresh);
function saveBot(payload: BotCreatePayload) { void create(payload); }
function openConfig(bot: QQBot) { configBot.value = bot; }
function saveConfig(patch: Partial<QQBot>) { if (configBot.value) void update(configBot.value.id, patch); configBot.value = null; }
function deleteBot() { if (configBot.value) { const deletedId = configBot.value.id; void remove(deletedId); if (selectedBotId.value === deletedId) selectedBotId.value = ''; } configBot.value = null; }
function capabilityEnabled(key: BotCapabilityKey) { return Boolean(selectedBot.value?.capabilities.includes(key)); }
function toggleCapability(key: BotCapabilityKey, value: boolean) {
  if (!selectedBot.value) return;
  const current = selectedBot.value.capabilities;
  const next = value ? [...new Set([...current, key])] : current.filter(item => item !== key);
  void saveCapabilities(selectedBot.value.id, capabilities.map(item => ({ code: item.key, enabled: next.includes(item.key) })));
}
</script>

<template>
  <div class="qq-bot-page">
    <div class="bot-page-heading"><div><div class="bot-title-line"><h2>QQ Bot</h2><span v-if="qqBotMockMode" class="demo-badge">演示模式</span></div><p>连接 QQ，让 AI 学习助手随时陪伴你的学习。</p></div><div class="bot-heading-actions"><button class="button-secondary" type="button" @click="refresh"><AppIcon name="refresh" :size="16" />刷新状态</button><button class="button-primary" type="button" @click="createOpen = true"><AppIcon name="plus" :size="16" />添加机器人</button></div></div>
    <div v-if="qqBotMockMode" class="mock-notice"><AppIcon name="info" :size="16" /><span>当前使用本地 Mock 数据。机器人在线、消息和连接测试结果仅用于界面演示，后端接入后会自动切换真实状态。</span></div>
    <BotStatistics :statistics="statistics" />
    <nav class="bot-tabs" aria-label="QQ Bot 功能"><button v-for="tab in tabs" :key="tab.key" type="button" :class="{ active: activeTab === tab.key }" @click="activeTab = tab.key">{{ tab.label }}<span v-if="tab.key === 'messages'">{{ messages.length }}</span></button></nav>
    <div v-if="error" class="bot-error"><AppIcon name="info" :size="16" />{{ error }}<button type="button" @click="refresh">重试</button></div>
    <section v-if="activeTab === 'management'" class="bot-tab-panel"><div class="bot-filter-bar"><div class="search-input"><AppIcon name="search" :size="16" /><input v-model="query" placeholder="按名称或标识搜索" /></div><select v-model="protocolFilter"><option value="all">全部协议</option><option value="qq-official">QQ 官方 API</option><option value="onebot11">OneBot 11</option></select><select v-model="statusFilter"><option value="all">全部状态</option><option value="running">运行中</option><option value="stopped">已停止</option><option value="unconfigured">未配置</option><option value="error">连接异常</option></select></div><div v-if="loading && !bots.length" class="bot-loading"><span></span><span></span></div><div v-else-if="filteredBots.length" class="bot-card-grid"><BotCard v-for="bot in filteredBots" :key="bot.id" :bot="bot" @configure="openConfig" @logs="activeTab = 'logs'" @toggle="toggle" /></div><div v-else class="bot-empty"><div class="empty-icon"><AppIcon name="bot" :size="26" /></div><h3>创建你的第一个 QQ 学习助手</h3><p>连接 QQ 机器人，并为它配置 AI 模型和学习能力。</p><button class="button-primary" type="button" @click="createOpen = true"><AppIcon name="plus" :size="16" />添加机器人</button></div></section>
    <section v-else-if="activeTab === 'capabilities'" class="bot-tab-panel"><div class="capability-toolbar"><div><h3>学习能力</h3><p>为每个机器人选择可以使用的 StudyFlow 功能。</p></div><select v-if="bots.length" v-model="selectedBotId"><option v-for="bot in bots" :key="bot.id" :value="bot.id">{{ bot.name }}</option></select></div><div v-if="selectedBot" class="capability-grid"><BotCapabilityCard v-for="capability in capabilities" :key="capability.key" :icon="capability.icon" :title="capability.title" :description="capability.description" :example="capability.example" :pending="'pending' in capability && capability.pending" :model-value="capabilityEnabled(capability.key)" @update:model-value="toggleCapability(capability.key, $event)" /></div><div v-else class="tab-empty"><AppIcon name="bot" :size="26" /><strong>请先添加机器人</strong><span>添加机器人后才能配置学习能力。</span></div></section>
    <BotMessagesView v-else-if="activeTab === 'messages'" :messages="messages" :bots="bots" /><BotLogsView v-else :logs="logs" :bots="bots" @refresh="refresh" @clear="clearLogs" />
    <BotCreateDialog :open="createOpen" :model-options="modelOptions" @close="createOpen = false" @save="saveBot" /><BotConfigDrawer :bot="configBot" :model-options="modelOptions" @close="configBot = null" @save="saveConfig" @delete="deleteBot" />
  </div>
</template>
