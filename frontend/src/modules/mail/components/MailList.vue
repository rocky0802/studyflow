<script setup lang="ts">
import { formatBusinessTime } from '../../../shared/utils/businessTime';
import AppIcon from '@/shared/components/AppIcon.vue';
import { mailSendLabels, type MailFolderView, type MailMessage } from '../types/mail.types';

defineProps<{ messages: MailMessage[]; folder: MailFolderView; selectedId: string; loading: boolean; syncing: boolean; error: string; total: number; page: number; hasNext: boolean; keyword: string; pendingFlags: ReadonlySet<string> }>();
const emit = defineEmits<{ select: [message: MailMessage]; toggleFlag: [message: MailMessage]; search: [value: string]; page: [value: number]; retry: [] }>();
const emptyLabels: Record<MailFolderView, string> = { inbox: '收件箱为空', sent: '暂无发送记录', flagged: '暂无重点邮件' };

function date(value?: string) {
  return formatBusinessTime(value, 'short');
}

function correspondent(message: MailMessage) {
  if (message.folder === 'sent') return message.to.join('、') || '无收件人';
  return message.fromName || message.fromEmail || '未知发件人';
}
</script>

<template>
  <section class="mail-list-panel" aria-label="邮件列表" :aria-busy="loading || syncing">
    <div class="mail-list-toolbar">
      <label class="mail-search"><AppIcon name="search" :size="16" /><input :value="keyword" type="search" aria-label="搜索邮件" placeholder="搜索主题或邮件地址" @input="emit('search', ($event.target as HTMLInputElement).value)" /></label>
    </div>
    <div v-if="syncing" class="mail-list-status" role="status">正在同步邮件…</div>
    <div v-if="error" class="mail-list-status" role="alert">{{ error }} <button v-if="!messages.length" class="mail-button" type="button" @click="emit('retry')">重试</button></div>
    <div v-if="loading" class="mail-empty" role="status">正在读取邮件…</div>
    <div v-else-if="!messages.length && !error && !syncing" class="mail-empty">
      <AppIcon :name="folder === 'flagged' ? 'flag' : 'mail'" :size="26" /><strong>{{ keyword.trim() ? '没有匹配的邮件' : emptyLabels[folder] }}</strong>
    </div>
    <div v-else class="mail-message-list">
      <div v-for="message in messages" :key="message.id" class="mail-message-entry" :class="{ active: selectedId === message.id, unread: message.folder === 'inbox' && message.unread }">
        <button type="button" class="mail-message-row" :aria-pressed="selectedId === message.id" @click="emit('select', message)">
          <span class="mail-unread-dot" aria-hidden="true"></span>
          <span class="mail-message-main">
            <strong>{{ correspondent(message) }}</strong>
            <small v-if="message.folder === 'inbox' && message.fromName && message.fromEmail">{{ message.fromEmail }}</small>
            <span>{{ message.subject || '(无主题)' }}</span>
            <em>{{ message.preview || '无正文摘要' }}</em>
          </span>
          <span class="mail-message-meta">
            <time :datetime="message.receivedAt || message.sentAt">{{ date(message.receivedAt || message.sentAt) }}</time>
            <span v-if="message.folder === 'inbox' && message.unread" class="mail-visually-hidden">未读</span>
            <span v-if="message.folder === 'sent' && message.sendStatus" :class="`mail-send-${message.sendStatus}`">{{ mailSendLabels[message.sendStatus] }}</span>
            <span v-if="message.hasAttachments" title="包含附件"><AppIcon name="paperclip" :size="14" /><span class="mail-visually-hidden">包含附件</span></span>
          </span>
        </button>
        <button class="mail-flag-button" type="button" :aria-pressed="message.flagged === true" :disabled="pendingFlags.has(message.id)" :title="message.flagged ? '取消重点标记' : '标记为重点邮件'" :aria-label="`${message.flagged ? '取消重点标记' : '标记为重点邮件'}：${message.subject || '(无主题)'}`" @click="emit('toggleFlag', message)">
          <AppIcon name="flag" :size="16" />
        </button>
      </div>
    </div>
    <footer class="mail-list-footer">
      <span>{{ total }} 封邮件</span>
      <div><button type="button" class="mail-button" :disabled="page <= 1 || loading" @click="emit('page', page - 1)">上一页</button><span>第 {{ page }} 页</span><button type="button" class="mail-button" :disabled="!hasNext || loading" @click="emit('page', page + 1)">下一页</button></div>
    </footer>
  </section>
</template>
