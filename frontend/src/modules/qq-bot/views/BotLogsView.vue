<script setup lang="ts">
import { computed, onUnmounted, ref, watch } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import type { BotLog, QQBot } from '../types/qq-bot.types';
const props = defineProps<{ logs: BotLog[]; bots: QQBot[] }>();
const emit = defineEmits<{ refresh: []; clear: [] }>();
const query = ref(''); const level = ref('all'); const category = ref('all'); const botFilter = ref('all'); const autoRefresh = ref(false);
const filtered = computed(() => props.logs.filter(log => (!query.value || log.message.toLowerCase().includes(query.value.toLowerCase()) || log.category.toLowerCase().includes(query.value.toLowerCase())) && (level.value === 'all' || log.level === level.value) && (category.value === 'all' || log.category === category.value) && (botFilter.value === 'all' || log.botId === botFilter.value)));
const botName = (id: string) => props.bots.find(bot => bot.id === id)?.name || '未知机器人';
const format = (date: string) => new Intl.DateTimeFormat('zh-CN', { month: 'numeric', day: 'numeric', hour: '2-digit', minute: '2-digit', second: '2-digit' }).format(new Date(date));
async function copy(message: string) { await navigator.clipboard?.writeText(message); }
function exportLogs() { const content = filtered.value.map(log => `${format(log.createdAt)} [${log.level}] ${botName(log.botId)} ${log.category}: ${log.message}`).join('\n'); const url = URL.createObjectURL(new Blob([content], { type: 'text/plain;charset=utf-8' })); const link = document.createElement('a'); link.href = url; link.download = 'studyflow-qq-bot-logs.txt'; link.click(); URL.revokeObjectURL(url); }
function clearLogs() { if (window.confirm('确定清理当前机器人运行日志吗？')) emit('clear'); }
let timer: number | undefined;
function stopAutoRefresh() { if (timer !== undefined) { window.clearInterval(timer); timer = undefined; } }
watch(autoRefresh, enabled => { stopAutoRefresh(); if (enabled) timer = window.setInterval(() => emit('refresh'), 15_000); });
onUnmounted(stopAutoRefresh);
</script>
<template><section class="bot-tab-panel"><div class="log-toolbar"><div class="search-input"><AppIcon name="search" :size="16" /><input v-model="query" placeholder="搜索日志关键词" /></div><select v-model="botFilter"><option value="all">全部机器人</option><option v-for="bot in bots" :key="bot.id" :value="bot.id">{{ bot.name }}</option></select><select v-model="level"><option value="all">全部级别</option><option>DEBUG</option><option>INFO</option><option>WARN</option><option>ERROR</option></select><select v-model="category"><option value="all">全部类型</option><option v-for="item in [...new Set(logs.map(log => log.category))]" :key="item">{{ item }}</option></select><label class="auto-refresh"><input v-model="autoRefresh" type="checkbox" /> 自动刷新</label><button class="button-secondary" type="button" @click="emit('refresh')"><AppIcon name="refresh" :size="15" />刷新日志</button><button class="button-ghost" type="button" @click="exportLogs"><AppIcon name="download" :size="15" />导出</button><button class="button-ghost" type="button" @click="clearLogs"><AppIcon name="trash" :size="15" />清理</button></div><div class="log-list"><div v-for="log in filtered" :key="log.id" class="log-row"><time>{{ format(log.createdAt) }}</time><span class="log-level" :class="log.level.toLowerCase()">{{ log.level }}</span><span class="log-category">{{ log.category }}</span><span class="log-bot">{{ botName(log.botId) }}</span><code>{{ log.message }}</code><button type="button" aria-label="复制日志" @click="copy(log.message)"><AppIcon name="copy" :size="14" /></button></div><div v-if="!filtered.length" class="tab-empty"><AppIcon name="list" :size="26" /><strong>没有匹配的日志</strong><span>调整筛选条件后再试。</span></div></div></section></template>
