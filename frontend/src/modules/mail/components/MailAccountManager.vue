<script setup lang="ts">
import { ref } from 'vue';
import ProfileDialog from '@/modules/profile/components/ProfileDialog.vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import { mailError } from '../api/mail.api';
import { mailConnectionLabels, type MailAccount } from '../types/mail.types';
import MailAccountDialog from './MailAccountDialog.vue';

const props = defineProps<{ open: boolean; accounts: MailAccount[]; unavailable: boolean; removeAccount: (id: string) => Promise<void> }>();
const emit = defineEmits<{ close: []; saved: [account: MailAccount] }>();
const dialogOpen = ref(false);
const editing = ref<MailAccount | null>(null);
const deleting = ref(false);
const error = ref('');

function edit(account: MailAccount | null) {
  editing.value = account;
  dialogOpen.value = true;
}

function close() {
  error.value = '';
  emit('close');
}

async function remove(account: MailAccount) {
  if (deleting.value || !window.confirm(`删除邮件模块中的邮箱配置 ${account.emailAddress}？`)) return;
  error.value = '';
  deleting.value = true;
  try {
    await props.removeAccount(account.id);
  } catch (cause) {
    error.value = mailError(cause, '删除邮箱配置失败。');
  } finally {
    deleting.value = false;
  }
}
</script>

<template>
  <ProfileDialog :open="open" title="邮箱账户管理" :busy="deleting" @close="close">
    <p v-if="error" class="mail-error" role="alert">{{ error }}</p>
    <div v-if="!accounts.length" class="mail-empty mail-account-empty">
      <AppIcon name="mail" :size="26" /><strong>{{ unavailable ? '邮件服务尚未接入' : '尚未配置邮箱' }}</strong>
    </div>
    <div v-else class="mail-account-list">
      <article v-for="account in accounts" :key="account.id" class="mail-account-row">
        <div class="mail-account-icon"><AppIcon name="mail" :size="18" /></div>
        <div class="mail-account-copy"><strong>{{ account.emailAddress }}</strong><span v-if="account.displayName">{{ account.displayName }}</span></div>
        <span class="mail-status" :class="account.connectionStatus"><i></i>{{ mailConnectionLabels[account.connectionStatus] }}</span>
        <button class="icon-button" type="button" :disabled="deleting" :aria-label="`编辑 ${account.emailAddress}`" @click="edit(account)"><AppIcon name="pencil" :size="16" /></button>
        <button class="icon-button mail-danger-icon" type="button" :disabled="deleting" :aria-label="`删除 ${account.emailAddress}`" @click="remove(account)"><AppIcon name="trash" :size="16" /></button>
      </article>
    </div>
    <template #footer><button class="mail-button mail-button-primary" type="button" :disabled="deleting" @click="edit(null)"><AppIcon name="plus" :size="16" />添加邮箱</button></template>
  </ProfileDialog>
  <MailAccountDialog :open="dialogOpen" :account="editing" :unavailable="unavailable" @close="dialogOpen = false" @saved="dialogOpen = false; emit('saved', $event)" />
</template>
