<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { onBeforeRouteLeave } from 'vue-router';
import ProfileDialog from '@/modules/profile/components/ProfileDialog.vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import { mailApi, mailError } from '../api/mail.api';
import type { MailAccount, MailMessage } from '../types/mail.types';

const props = defineProps<{ open: boolean; accounts: MailAccount[]; selectedAccountId: string; replyTo: MailMessage | null }>();
const emit = defineEmits<{ close: []; sent: [accountId: string] }>();

const accountId = ref('');
const to = ref('');
const cc = ref('');
const subject = ref('');
const textBody = ref('');
const files = ref<File[]>([]);
const sending = ref(false);
const sendOutcomeUnknown = ref(false);
const error = ref('');
const dirty = ref(false);
const fileInput = ref<HTMLInputElement | null>(null);
const uploadedFiles = new Map<File, string>();

const validEmail = /^[^\s@,;<>]+@[^\s@,;<>]+\.[^\s@,;<>]+$/;
function addresses(value: string) { return value.split(/[;,，；\s]+/).filter(Boolean); }
const recipients = computed(() => addresses(to.value));
const ccRecipients = computed(() => addresses(cc.value));
const invalidRecipients = computed(() => [...recipients.value, ...ccRecipients.value].filter(item => !validEmail.test(item)));
const canSend = computed(() => props.accounts.some(account => account.id === accountId.value)
  && !sendOutcomeUnknown.value && recipients.value.length > 0 && !invalidRecipients.value.length && Boolean(subject.value.trim() && textBody.value.trim()));

watch(() => props.open, open => {
  uploadedFiles.clear();
  files.value = [];
  error.value = '';
  sendOutcomeUnknown.value = false;
  dirty.value = false;
  accountId.value = open ? props.replyTo?.accountId ?? props.selectedAccountId : '';
  to.value = open ? props.replyTo?.fromEmail ?? '' : '';
  cc.value = '';
  const replySubject = open ? props.replyTo?.subject ?? '' : '';
  subject.value = open && props.replyTo ? (/^re:/i.test(replySubject) ? replySubject : `Re: ${replySubject || '(无主题)'}`) : '';
  textBody.value = '';
});

function canClose() {
  if (sending.value) return false;
  if (sendOutcomeUnknown.value) return window.confirm('邮件可能已被邮箱服务器接受，关闭后请先检查发件箱，再决定是否重发。确定关闭吗？');
  return !dirty.value || window.confirm('邮件尚未发送，确定放弃草稿吗？');
}

function close() {
  if (canClose()) emit('close');
}

onBeforeRouteLeave(() => !props.open || canClose());

function pickFiles(event: Event) {
  const input = event.target as HTMLInputElement;
  const selected = Array.from(input.files ?? []);
  files.value.push(...selected);
  if (selected.length) dirty.value = true;
  input.value = '';
}

function removeFile(file: File) {
  files.value = files.value.filter(item => item !== file);
  uploadedFiles.delete(file);
  dirty.value = true;
}

async function send() {
  if (!canSend.value || sending.value) return;
  sending.value = true;
  error.value = '';
  try {
    const attachmentIds: string[] = [];
    for (const file of files.value) {
      let id = uploadedFiles.get(file);
      if (!id) {
        id = (await mailApi.uploadAttachment(file)).id;
        uploadedFiles.set(file, id);
      }
      attachmentIds.push(id);
    }
    const result = await mailApi.send({ accountId: accountId.value, to: recipients.value, cc: ccRecipients.value, subject: subject.value.trim(), textBody: textBody.value, attachmentIds });
    if (result?.sendStatus !== 'sent') {
      sendOutcomeUnknown.value = result?.sendStatus === 'pending';
      throw new Error(result?.errorMessage || (result?.sendStatus === 'failed' ? '邮件发送失败。' : '后端尚未确认邮件发送成功。'));
    }
    dirty.value = false;
    emit('sent', accountId.value);
  } catch (cause) {
    error.value = mailError(cause, '发送失败，请稍后重试。');
  } finally {
    sending.value = false;
  }
}
</script>

<template>
  <ProfileDialog :open="open" :title="replyTo ? '回复邮件' : '写邮件'" :busy="sending" @close="close">
    <form id="mail-compose-form" class="mail-modal-body" @submit.prevent="send" @input="dirty = true" @change="dirty = true">
      <fieldset :disabled="sending">
        <label>发件邮箱<select v-model="accountId" required><option v-for="account in accounts" :key="account.id" :value="account.id">{{ account.emailAddress }}</option></select></label>
        <label>收件人<input v-model="to" type="text" required placeholder="多个地址用逗号或空格分隔" /></label>
        <label>抄送（可选）<input v-model="cc" type="text" placeholder="多个地址用逗号或空格分隔" /></label>
        <p v-if="invalidRecipients.length" class="mail-field-error">地址格式不正确 · {{ invalidRecipients.join('、') }}</p>
        <label>主题<input v-model="subject" type="text" required /></label>
        <label>正文<textarea v-model="textBody" rows="9" required></textarea></label>
        <div class="mail-compose-files">
          <input ref="fileInput" type="file" multiple hidden @change="pickFiles" />
          <button class="mail-button" type="button" @click="fileInput?.click()"><AppIcon name="paperclip" :size="15" />添加附件</button>
        </div>
        <ul v-if="files.length" class="mail-file-list">
          <li v-for="(file, index) in files" :key="index">
            <AppIcon name="file" :size="15" /><span>{{ file.name }}</span><small>{{ Math.ceil(file.size / 1024) }} KB</small>
            <button class="icon-button" type="button" :aria-label="`移除 ${file.name}`" @click="removeFile(file)"><AppIcon name="close" :size="14" /></button>
          </li>
        </ul>
      </fieldset>
      <p v-if="error" class="mail-error" role="alert">{{ error }}</p>
    </form>
    <template #footer>
      <button class="mail-button" type="button" :disabled="sending" @click="close">取消</button>
      <button class="mail-button mail-button-primary" type="submit" form="mail-compose-form" :disabled="!canSend || sending"><AppIcon name="arrow-up" :size="15" />{{ sending ? '发送中…' : '发送邮件' }}</button>
    </template>
  </ProfileDialog>
</template>
