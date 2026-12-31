<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import BotFilterSelect from './BotFilterSelect.vue';
import { useBotHistory } from '../composables/useBotHistory';
import { botTime, duration } from '../utils/format';
import type { HistoryKind, QQBot } from '../types/qq-bot.types';

const props = defineProps<{ kind: HistoryKind; bots: QQBot[]; revision: number; initialBot?: string }>();
const emit = defineEmits<{ sync: [] }>();
const isLog = props.kind === 'logs'; const label = isLog ? '运行日志' : '消息记录';
const { filters, result, rows, selected, loading, deleting, auto, notice, error, detail, pending, scope, all, load, ask, confirm, show, copy, exportLogs } =
  useBotHistory(props.kind, props.initialBot ?? '', () => emit('sync'));
const names = computed(() => Object.fromEntries(props.bots.map(bot => [bot.id, bot.name])));
const categories = computed(() => Object.fromEntries((result.value?.categories ?? []).map(value => [value, value])));
const pageCount = computed(() => result.value ? Math.max(1, Math.ceil(result.value.total / result.value.pageSize)) : 1);
const dialog = ref<HTMLDialogElement>();
const actionLabel = computed(() => scope.value === 'FILTERED' ? '清理筛选结果' : scope.value === 'BOT' ? '清空此机器人' : `清空全部${label}`);
watch(() => props.revision, () => void load(undefined, false));
watch([pending, detail], () => {
  if (pending.value || detail.value) { if (!dialog.value?.open) dialog.value?.showModal(); }
  else dialog.value?.close();
}, { flush: 'post' });
function close() { if (!deleting.value) { pending.value = undefined; detail.value = undefined; } }
async function downloadLogs() {
  const logs = await exportLogs();
  if (!logs) return;
  const content = logs.map(row => 'message' in row ? `${botTime(row.createdAt)} UTC+8 [${row.level}] ${names.value[row.botId] || '未知机器人'} ${row.category}: ${row.message}` : '').join('\n');
  const url = URL.createObjectURL(new Blob([content], { type: 'text/plain;charset=utf-8' }));
  const link = document.createElement('a'); link.href = url; link.download = 'studyflow-qq-bot-logs.txt'; link.click(); URL.revokeObjectURL(url);
}
</script>
<template>
  <section class="bot-tab-panel bot-history" :aria-busy="loading || deleting">
    <div class="bot-filter-bar">
      <div class="search-input"><AppIcon name="search" :size="16" /><input v-model="filters.keyword" maxlength="100" type="search" :placeholder="isLog ? '搜索日志内容或事件类型' : '搜索消息内容或昵称'" /></div>
      <BotFilterSelect v-model="filters.botId" label="全部机器人" :options="names" />
      <slot name="filters" :filters="filters" :categories="categories" />
      <button class="button-secondary" type="button" :disabled="loading || deleting" @click="load()"><AppIcon name="refresh" :size="15" />刷新</button>
    </div>
    <div class="history-actions">
      <span>北京时间 UTC+8</span>
      <label class="auto-refresh"><input v-model="auto" type="checkbox" /> 自动刷新</label>
      <button v-if="isLog" class="button-ghost" type="button" :disabled="!rows.length || loading" @click="downloadLogs"><AppIcon name="download" :size="15" />{{ (result?.total ?? 0) > 500 ? '导出最近 500 条' : '导出筛选结果' }}</button>
      <button class="button-ghost" type="button" :disabled="!selected.length || deleting" @click="ask(selected)">删除所选 ({{ selected.length }})</button>
      <button class="danger-button" type="button" :disabled="!rows.length || deleting" @click="ask()"><AppIcon name="trash" :size="15" />{{ actionLabel }}</button>
    </div>
    <p v-if="notice" role="status">{{ notice }}</p><p v-if="error" role="alert" class="bot-error">{{ error }}</p>
    <div class="message-table-wrap">
      <table class="message-table" :class="kind">
        <thead><tr><th style="width: 40px"><input v-model="all" type="checkbox" aria-label="全选当前页" :disabled="!rows.length" :indeterminate="!!selected.length && !all" /></th>
          <th style="width: 164px">时间</th><slot name="head" /><th :style="{width: isLog ? '112px' : '86px'}">操作</th></tr></thead>
        <tbody><tr v-for="row in rows" :key="row.id">
          <td><input v-model="selected" type="checkbox" :value="row.id" :aria-label="`选择${label} ${row.id}`" /></td>
          <td :title="`${botTime(row.createdAt)} UTC+8`"><time :datetime="row.createdAt">{{ botTime(row.createdAt) }}</time></td>
          <slot name="cells" :row="row" :botName="names[row.botId] || '未知机器人'" />
          <td class="history-icons">
            <button title="查看详情" aria-label="查看详情" type="button" @click="show(row)"><AppIcon name="eye" :size="16" /></button>
            <button v-if="'message' in row" type="button" title="复制日志" aria-label="复制日志" @click="copy(row.message)"><AppIcon name="copy" :size="15" /></button>
            <button :title="`删除${label}`" :aria-label="`删除${label}`" type="button" @click="ask([row.id])"><AppIcon name="trash" :size="15" /></button>
          </td>
        </tr></tbody>
      </table>
      <div v-if="!rows.length && !error" class="tab-empty"><AppIcon :name="isLog ? 'list' : 'message'" :size="24" /><strong>{{ loading || !result ? '正在加载…' : `没有匹配的${label}` }}</strong></div>
    </div>
    <footer v-if="result" class="pagination"><span>共 {{ result.total }} 条{{ label }}</span><div>
      <button type="button" :disabled="loading || result.page <= 1" @click="load(result.page - 1, false)">上一页</button>
      <b>{{ result.page }} / {{ pageCount }}</b>
      <button type="button" :disabled="loading || result.page >= pageCount" @click="load(result.page + 1, false)">下一页</button>
    </div></footer>
    <dialog ref="dialog" v-dialog-overlay="close" class="history-dialog" aria-labelledby="history-dialog-title">
      <template v-if="pending">
        <h3 id="history-dialog-title">确认删除{{ label }}？</h3>
        <p v-if="Array.isArray(pending)">将永久删除已选的 {{ pending.length }} 条{{ label }}。</p>
        <template v-else>
          <p>范围：{{ pending.filter.botId ? names[pending.filter.botId] || pending.filter.botId : '当前账号的全部机器人' }}{{ pending.scope === 'FILTERED' ? '中符合当前筛选条件的记录' : '的全部记录' }}，包括其他页。</p>
          <p>仅删除 {{ botTime(pending.before) }}.{{ String(new Date(pending.before).getMilliseconds()).padStart(3, '0') }}（北京时间）之前的{{ label }}。</p>
        </template>
        <p>{{ isLog ? '不影响机器人运行或系统安全审计日志。' : '只删除 StudyFlow 本地历史，不会撤回 QQ 客户端中的消息。' }}此操作无法撤销。</p>
        <footer><button class="button-secondary" :disabled="deleting" @click="close">取消</button><button class="danger-button" :disabled="deleting" @click="confirm">{{ deleting ? '正在删除…' : '确认删除' }}</button></footer>
      </template>
      <template v-else-if="detail">
        <h3 id="history-dialog-title">{{ label }}详情</h3>
        <p>{{ names[detail.botId] }} · {{ botTime(detail.createdAt) }} UTC+8</p>
        <template v-if="'content' in detail">
          <p>{{ detail.senderDisplayName }} · {{ detail.source === 'group' ? '群聊' : '私聊' }} · 耗时 {{ duration(detail.responseTimeMs) }}</p>
          <p v-if="detail.eventAt">QQ 事件时间：{{ botTime(detail.eventAt) }} UTC+8</p>
          <p v-if="detail.modelId">模型配置：{{ detail.modelId }}</p>
          <p v-if="detail.errorCode">处理说明：{{ detail.errorCode === 'UNSUPPORTED_ATTACHMENT' ? '暂不支持纯附件消息' : detail.errorCode }}</p>
          <pre>{{ detail.content || '无文本内容' }}</pre>
          <template v-if="detail.reply"><h4>{{ detail.status === 'failed' ? '发送失败的回复' : '关联回复' }}</h4><pre>{{ detail.reply }}</pre></template>
        </template>
        <template v-else><p>{{ detail.level }} · {{ detail.category }}</p><pre>{{ detail.message }}</pre></template>
        <p role="status">{{ error || notice }}</p>
        <footer><button class="button-secondary" @click="close">关闭</button><button class="button-primary" @click="copy('content' in detail ? detail.content : detail.message)">复制完整内容</button></footer>
      </template>
    </dialog>
  </section>
</template>
