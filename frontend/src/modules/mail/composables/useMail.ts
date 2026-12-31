import { computed, ref } from 'vue';
import { ApiError } from '@/shared/api/client';
import { mailAccountsUnavailable, mailApi, mailAuthorizationFailed, mailError, mailFlagError } from '../api/mail.api';
import type { MailAccount, MailFolderView, MailMessage } from '../types/mail.types';

export function useMail() {
  const accounts = ref<MailAccount[]>([]);
  const selectedAccountId = ref('');
  const folder = ref<MailFolderView>('inbox');
  const messages = ref<MailMessage[]>([]);
  const selectedId = ref('');
  const selectedMessage = ref<MailMessage | null>(null);
  const keyword = ref('');
  const page = ref(1);
  const total = ref(0);
  const hasNext = ref(false);
  const accountLoading = ref(true);
  const loading = ref(false);
  const syncing = ref(false);
  const detailLoading = ref(false);
  const accountError = ref('');
  const listError = ref('');
  const detailError = ref('');
  const flagError = ref('');
  const pendingFlags = ref(new Set<string>());
  const serviceUnavailable = ref(false);
  const selectedAccount = computed(() => accounts.value.find(account => account.id === selectedAccountId.value));
  let listRequest = 0;
  let detailRequest = 0;

  function clearDetail() {
    detailRequest++;
    selectedId.value = '';
    selectedMessage.value = null;
    detailLoading.value = false;
    detailError.value = '';
  }

  async function loadAccounts() {
    accountLoading.value = true;
    accountError.value = '';
    serviceUnavailable.value = false;
    try {
      accounts.value = await mailApi.listAccounts();
      if (!selectedAccount.value) selectedAccountId.value = accounts.value.find(account => account.isDefault)?.id ?? accounts.value[0]?.id ?? '';
    } catch (error) {
      serviceUnavailable.value = mailAccountsUnavailable(error);
      accountError.value = serviceUnavailable.value ? '邮件服务尚未接入后端。' : mailError(error, '读取邮箱账户失败。');
    } finally {
      accountLoading.value = false;
    }
  }

  async function loadMessages(targetPage = 1, keepDetail = false) {
    const request = ++listRequest;
    const accountId = selectedAccountId.value;
    const currentFolder = folder.value;
    if (!keepDetail) clearDetail();
    listError.value = '';
    flagError.value = '';
    messages.value = [];
    total.value = 0;
    hasNext.value = false;
    page.value = targetPage;
    loading.value = Boolean(accountId);
    if (!accountId) return;
    try {
      const options = { accountId, page: targetPage, pageSize: 20, keyword: keyword.value.trim() };
      const result = currentFolder === 'sent' ? await mailApi.listSent(options) : await mailApi.listMessages(options, currentFolder === 'flagged');
      if (request !== listRequest) return;
      if (currentFolder === 'flagged' && result.items.some(message => message.flagged !== true)) {
        listError.value = '后端暂不支持查询重点邮件。';
        return;
      }
      if (keepDetail && targetPage > 1 && result.items.length === 0) {
        await loadMessages(Math.max(1, Math.min(targetPage - 1, Math.ceil(result.total / options.pageSize))), true);
        return;
      }
      messages.value = result.items;
      page.value = result.page;
      total.value = result.total;
      hasNext.value = result.hasNext;
    } catch (error) {
      if (request === listRequest) listError.value = mailError(error, '读取邮件列表失败。');
    } finally {
      if (request === listRequest) loading.value = false;
    }
  }

  async function openMessage(message: Pick<MailMessage,'id'> & Partial<MailMessage>) {
    const request = ++detailRequest;
    selectedId.value = message.id;
    selectedMessage.value = null;
    detailError.value = '';
    detailLoading.value = true;
    try {
      const detail = await mailApi.getMessage(message.id);
      if (request !== detailRequest) return;
      if (message.flagged !== undefined) detail.flagged = message.flagged;
      selectedMessage.value = detail;
      detailLoading.value = false;
      if (message.folder === 'inbox' && (detail.unread || message.unread)) {
        await mailApi.markAsRead(message.id);
        const row = messages.value.find(item => item.id === message.id && item.accountId === message.accountId);
        if (row) row.unread = false;
        if (request === detailRequest && selectedMessage.value) selectedMessage.value.unread = false;
      }
    } catch (error) {
      if (request === detailRequest) detailError.value = mailError(error, '读取邮件或更新已读状态失败。');
    } finally {
      if (request === detailRequest) detailLoading.value = false;
    }
  }

  async function toggleFlag(message: MailMessage) {
    const { id, accountId } = message;
    if (pendingFlags.value.has(id)) return;
    const flagged = !message.flagged;
    pendingFlags.value.add(id);
    flagError.value = '';
    try {
      await mailApi.setFlag(id, flagged);
      message.flagged = flagged;
      if (selectedAccountId.value !== accountId) return;
      const row = messages.value.find(item => item.id === id);
      if (row) row.flagged = flagged;
      if (selectedMessage.value?.id === id) selectedMessage.value.flagged = flagged;
      if (folder.value === 'flagged') {
        if (!flagged && selectedId.value === id) clearDetail();
        await loadMessages(page.value, true);
      }
    } catch (error) {
      if (selectedAccountId.value === accountId) flagError.value = mailFlagError(error);
    } finally {
      pendingFlags.value.delete(id);
    }
  }

  async function refresh() {
    const accountId = selectedAccountId.value;
    if (!accountId) return;
    const currentFolder = folder.value;
    if (currentFolder === 'flagged') return loadMessages();
    if (syncing.value) return;
    const request = listRequest;
    const isCurrentList = () => request === listRequest && selectedAccountId.value === accountId && folder.value === currentFolder;
    syncing.value = true;
    listError.value = '';
    try {
      await mailApi.syncAccount(accountId);
      await loadAccounts();
      if (isCurrentList()) await loadMessages();
    } catch (error) {
      const account = accounts.value.find(item => item.id === accountId);
      if (account && mailAuthorizationFailed(error)) account.connectionStatus = 'auth_expired';
      if (account && error instanceof ApiError && error.code === 'MAIL_CONNECTION_FAILED') account.connectionStatus = 'failed';
      if (isCurrentList()) listError.value = mailError(error, '同步邮件失败。');
    } finally {
      syncing.value = false;
    }
  }

  async function initialize() {
    await loadAccounts();
    await loadMessages();
  }

  function selectAccount(accountId: string) {
    if (selectedAccountId.value === accountId) return;
    selectedAccountId.value = accountId;
    return loadMessages();
  }

  function selectFolder(next: MailFolderView) {
    if (folder.value === next) return;
    folder.value = next;
    return loadMessages();
  }

  async function accountSaved(account: MailAccount) {
    const exists = accounts.value.some(item => item.id === account.id);
    accounts.value = exists ? accounts.value.map(item => item.id === account.id ? account : item) : [...accounts.value, account];
    selectedAccountId.value = account.id;
    await loadMessages();
  }

  async function removeAccount(id: string) {
    await mailApi.deleteAccount(id);
    accounts.value = accounts.value.filter(account => account.id !== id);
    if (selectedAccountId.value === id) await selectAccount(accounts.value[0]?.id ?? '');
  }

  return {
    accounts, selectedAccountId, selectedAccount, folder, messages, selectedId, selectedMessage, keyword, page, total, hasNext,
    accountLoading, loading, syncing, detailLoading, accountError, listError, detailError, flagError, pendingFlags, serviceUnavailable,
    initialize, loadMessages, openMessage, clearDetail, refresh, accountSaved, removeAccount, selectFolder, selectAccount, toggleFlag
  };
}
