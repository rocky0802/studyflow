<script setup lang="ts">
import { formatBusinessTime } from '../../../shared/utils/businessTime';
import { computed, ref } from 'vue';
import DOMPurify from 'dompurify';
import AppIcon from '@/shared/components/AppIcon.vue';
import { mailApi, mailError } from '../api/mail.api';
import { mailSendLabels, type MailAttachment, type MailMessage } from '../types/mail.types';

const props = defineProps<{ message: MailMessage | null; loading: boolean; error: string; hasSelection: boolean; flagPending: boolean }>();
const emit = defineEmits<{ reply: [message: MailMessage]; toggleFlag: [message: MailMessage]; back: [] }>();
const downloading = ref(new Set<string>());
const downloadError = ref<{ messageId: string; text: string } | null>(null);

const safeHtml = computed(() => {
  if (!props.message?.htmlBody) return '';
  const template = document.createElement('template');
  template.innerHTML = props.message.htmlBody;
  const sanitized = DOMPurify.sanitize(template.content, {
    ALLOWED_TAGS: ['a', 'b', 'blockquote', 'br', 'caption', 'code', 'div', 'em', 'h1', 'h2', 'h3', 'h4', 'hr', 'i', 'li', 'ol', 'p', 'pre', 'span', 'strong', 'table', 'tbody', 'td', 'th', 'thead', 'tr', 'u', 'ul'],
    ALLOWED_ATTR: ['href', 'colspan', 'rowspan', 'title'],
    ALLOW_DATA_ATTR: false,
    ALLOW_ARIA_ATTR: false,
    RETURN_DOM_FRAGMENT: true
  });
  if (!sanitized) return '';
  template.content.replaceChildren(sanitized);
  return template.innerHTML;
});

function date(value?: string) {
  return formatBusinessTime(value);
}

async function download(attachment: MailAttachment) {
  const messageId = props.message?.id;
  if (!messageId || downloading.value.has(attachment.id)) return;
  downloading.value.add(attachment.id);
  downloadError.value = null;
  try {
    const blob = await mailApi.downloadAttachment(attachment.id);
    const url = URL.createObjectURL(new Blob([blob], { type: 'application/octet-stream' }));
    const link = document.createElement('a');
    link.href = url;
    link.download = attachment.fileName;
    document.body.append(link);
    link.click();
    link.remove();
    window.setTimeout(() => URL.revokeObjectURL(url), 1000);
  } catch (error) {
    downloadError.value = { messageId, text: mailError(error, '附件下载失败。') };
  } finally {
    downloading.value.delete(attachment.id);
  }
}
</script>

<template>
  <section class="mail-detail-panel" aria-label="邮件详情" :aria-busy="loading">
    <button v-if="hasSelection" class="mail-button mail-detail-back" type="button" @click="emit('back')">返回列表</button>
    <p v-if="error" class="mail-error" role="alert">{{ error }}</p>
    <p v-if="loading" class="mail-detail-loading" role="status">正在加载邮件详情…</p>
    <div v-else-if="!message && !error" class="mail-detail-empty">
      <AppIcon name="mail" :size="28" /><strong>选择一封邮件</strong>
    </div>
    <template v-else-if="message">
      <header class="mail-detail-head">
        <h2>{{ message.subject || '(无主题)' }}</h2>
        <div class="mail-detail-actions">
          <button class="mail-button mail-flag-button" type="button" :aria-pressed="message.flagged === true" :disabled="flagPending" @click="emit('toggleFlag', message)"><AppIcon name="flag" :size="16" />{{ message.flagged ? '取消重点标记' : '标为重点' }}</button>
          <button v-if="message.folder === 'inbox' && message.fromEmail" class="mail-button" type="button" @click="emit('reply', message)"><AppIcon name="undo" :size="15" />回复</button>
        </div>
      </header>
      <dl class="mail-detail-meta">
        <div v-if="message.fromEmail"><dt>发件人</dt><dd>{{ message.fromName ? `${message.fromName} <${message.fromEmail}>` : message.fromEmail }}</dd></div>
        <div><dt>收件人</dt><dd>{{ message.to.join('、') || '—' }}</dd></div>
        <div v-if="message.cc.length"><dt>抄送</dt><dd>{{ message.cc.join('、') }}</dd></div>
        <div><dt>时间</dt><dd>{{ date(message.receivedAt || message.sentAt) }}</dd></div>
        <div v-if="message.sendStatus"><dt>结果</dt><dd :class="`mail-send-${message.sendStatus}`">{{ mailSendLabels[message.sendStatus] }}<template v-if="message.errorMessage"> · {{ message.errorMessage }}</template></dd></div>
      </dl>
      <div v-if="safeHtml" class="mail-html-body" v-html="safeHtml"></div>
      <div v-else class="mail-text-body">{{ message.textBody || '（邮件没有可显示的正文）' }}</div>
      <p v-if="message.htmlBody" class="mail-note"><AppIcon name="info" :size="14" />邮件图片已隐藏。</p>
      <section v-if="message.attachments.length" class="mail-attachments">
        <h3>附件（{{ message.attachments.length }}）</h3>
        <button v-for="attachment in message.attachments" :key="attachment.id" type="button" class="mail-attachment" :disabled="downloading.has(attachment.id)" @click="download(attachment)">
          <AppIcon name="paperclip" :size="15" /><span>{{ attachment.fileName }}</span><small>{{ Math.ceil(attachment.size / 1024) }} KB</small><AppIcon name="download" :size="15" />
        </button>
        <p v-if="downloadError?.messageId === message.id" class="mail-error" role="alert">{{ downloadError.text }}</p>
      </section>
    </template>
  </section>
</template>
