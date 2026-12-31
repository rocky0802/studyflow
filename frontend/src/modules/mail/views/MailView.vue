<script setup lang="ts">
import { onMounted, onUnmounted, ref } from 'vue';
import { useRoute } from 'vue-router';
import AppIcon from '@/shared/components/AppIcon.vue';
import MailAccountManager from '../components/MailAccountManager.vue';
import MailComposeDialog from '../components/MailComposeDialog.vue';
import MailDetail from '../components/MailDetail.vue';
import MailList from '../components/MailList.vue';
import { useMail } from '../composables/useMail';
import { mailConnectionLabels, type MailFolderView, type MailMessage } from '../types/mail.types';
import '@/modules/profile/styles/profile.css';
import '../styles/mail.css';

const {
  accounts, selectedAccountId, selectedAccount, folder, messages, selectedId, selectedMessage, keyword, page, total, hasNext,
  accountLoading, loading, syncing, detailLoading, accountError, listError, detailError, flagError, pendingFlags, serviceUnavailable,
  initialize, loadMessages, openMessage, clearDetail, refresh, accountSaved, removeAccount, selectFolder, selectAccount, toggleFlag
} = useMail();

const folders = [
  { id: 'inbox', label: '收件箱', icon: 'inbox' },
  { id: 'sent', label: '发件箱', icon: 'send' },
  { id: 'flagged', label: '重点邮件', icon: 'flag' }
] as const;
const accountManagerOpen = ref(false);
const composeOpen = ref(false);
const replyTo = ref<MailMessage | null>(null);
const notice = ref('');
let searchTimer: ReturnType<typeof setTimeout> | undefined;

const route = useRoute();
onMounted(async () => {
  await initialize();
  const id = route.query.message;
  if (typeof id === 'string' && id && !selectedId.value) await openMessage({id});
});
onUnmounted(() => clearTimeout(searchTimer));

function search(value: string) {
  keyword.value = value;
  clearTimeout(searchTimer);
  searchTimer = setTimeout(() => void loadMessages(), 300);
}

function changeFolder(next: MailFolderView) {
  if (next === folder.value) return;
  clearTimeout(searchTimer);
  return selectFolder(next);
}

function openCompose(message: MailMessage | null = null) {
  notice.value = '';
  replyTo.value = message;
  composeOpen.value = true;
}

function closeCompose() {
  composeOpen.value = false;
  replyTo.value = null;
}

async function sent(accountId: string) {
  closeCompose();
  notice.value = '邮件已发送。';
  clearTimeout(searchTimer);
  selectedAccountId.value = accountId;
  folder.value = 'sent';
  keyword.value = '';
  await loadMessages();
}
</script>

<template>
  <div class="mail-page">
    <header class="mail-page-heading">
      <div><h2>邮件收发</h2><p>连接你的邮箱，轻松接收和发送邮件。</p></div>
      <div class="mail-heading-actions">
        <button class="mail-button" type="button" :disabled="accountLoading" @click="accountManagerOpen = true"><AppIcon name="settings" :size="16" />邮箱配置</button>
        <button class="mail-button mail-button-primary" type="button" :disabled="!selectedAccount" @click="openCompose()"><AppIcon name="pencil" :size="16" />写邮件</button>
      </div>
    </header>

    <section v-if="selectedAccount" class="mail-account-bar" aria-label="当前邮箱账户">
      <label class="mail-account-controls"><AppIcon name="mail" :size="18" /><span class="mail-visually-hidden">切换邮箱账户</span>
        <select :value="selectedAccountId" :disabled="syncing" @change="selectAccount(($event.target as HTMLSelectElement).value)">
          <option v-for="account in accounts" :key="account.id" :value="account.id">{{ account.emailAddress }}</option>
        </select>
      </label>
      <div class="mail-account-controls">
        <span class="mail-status" :class="selectedAccount.connectionStatus"><i></i>{{ mailConnectionLabels[selectedAccount.connectionStatus] }}</span>
        <button class="mail-button" type="button" :disabled="syncing || loading" @click="refresh"><AppIcon name="refresh" :size="16" :class="{ 'mail-spin': syncing }" />{{ syncing ? '同步中…' : '刷新' }}</button>
      </div>
    </section>

    <div v-if="selectedAccount?.lastError" class="mail-alert" role="status"><AppIcon name="info" :size="16" />{{ selectedAccount.lastError }}</div>
    <p v-if="notice" class="mail-note" role="status">{{ notice }}</p>

    <nav class="mail-tabs" aria-label="邮件文件夹">
      <button v-for="item in folders" :key="item.id" type="button" :aria-pressed="folder === item.id" @click="changeFolder(item.id)">
        <AppIcon :name="item.icon" :size="16" /><span>{{ item.label }}</span>
      </button>
    </nav>
    <p v-if="folder === 'sent'" class="mail-local-note">显示 StudyFlow 发送记录，以及刷新时从邮箱已发送文件夹同步到的邮件。</p>
    <div v-if="accountLoading && !selectedAccount" class="mail-service-empty" role="status">正在读取邮箱账户…</div>
    <div v-else-if="!selectedAccount && accountError" class="mail-service-empty" role="alert">
      <AppIcon name="info" :size="26" /><h3>{{ accountError }}</h3>
      <button class="mail-button" type="button" @click="initialize">重试</button>
    </div>
    <div v-else-if="!selectedAccount" class="mail-service-empty">
      <AppIcon name="mail" :size="30" /><h3>尚未配置邮箱</h3>
      <button class="mail-button mail-button-primary" type="button" @click="accountManagerOpen = true"><AppIcon name="plus" :size="16" />配置邮箱</button>
    </div>
    <template v-else>
      <div v-if="accountError" class="mail-alert" role="alert"><AppIcon name="info" :size="16" /><span>{{ accountError }}</span><button class="mail-button" type="button" :disabled="accountLoading" @click="initialize">重试</button></div>
      <p v-if="flagError" class="mail-error" role="alert">{{ flagError }}</p>
      <div class="mail-workspace" :class="{ 'mail-has-selection': selectedId }">
        <MailList :messages="messages" :folder="folder" :selected-id="selectedId" :loading="loading" :syncing="syncing && folder !== 'flagged'" :error="listError" :total="total" :page="page" :has-next="hasNext" :keyword="keyword" :pending-flags="pendingFlags" @select="openMessage" @toggle-flag="toggleFlag" @search="search" @page="loadMessages" @retry="loadMessages(page)" />
        <MailDetail :message="selectedMessage" :loading="detailLoading" :error="detailError" :has-selection="Boolean(selectedId)" :flag-pending="Boolean(selectedMessage && pendingFlags.has(selectedMessage.id))" @toggle-flag="toggleFlag" @reply="openCompose" @back="clearDetail" />
      </div>
    </template>

    <MailAccountManager :open="accountManagerOpen" :accounts="accounts" :unavailable="serviceUnavailable" :remove-account="removeAccount" @close="accountManagerOpen = false" @saved="accountSaved" />
    <MailComposeDialog :open="composeOpen" :accounts="accounts" :selected-account-id="selectedAccountId" :reply-to="replyTo" @close="closeCompose" @sent="sent" />
  </div>
</template>
