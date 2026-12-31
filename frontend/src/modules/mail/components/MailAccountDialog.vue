<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import ProfileDialog from '@/modules/profile/components/ProfileDialog.vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import { mailApi, mailError } from '../api/mail.api';
import type { MailAccount, MailAccountInput, MailConnectionCheck, MailProvider } from '../types/mail.types';

const props = defineProps<{ open: boolean; account: MailAccount | null; unavailable: boolean }>();
const emit = defineEmits<{ close: []; saved: [account: MailAccount] }>();
const providers = {
  qq: { label: 'QQ 邮箱', imapHost: 'imap.qq.com', smtpHost: 'smtp.qq.com' },
  '163': { label: '163 邮箱', imapHost: 'imap.163.com', smtpHost: 'smtp.163.com' },
  '126': { label: '126 邮箱', imapHost: 'imap.126.com', smtpHost: 'smtp.126.com' },
  gmail: { label: 'Gmail', imapHost: 'imap.gmail.com', smtpHost: 'smtp.gmail.com' },
  outlook: { label: 'Outlook', imapHost: 'outlook.office365.com', smtpHost: 'smtp-mail.outlook.com' },
  custom: { label: '自定义邮箱', imapHost: '', smtpHost: '' }
} satisfies Record<MailProvider, { label: string; imapHost: string; smtpHost: string }>;
const providerOrder: MailProvider[] = ['qq', '163', '126', 'gmail', 'outlook', 'custom'];

function defaults(provider: MailProvider): MailAccountInput {
  const outlook = provider === 'outlook';
  return {
    provider, emailAddress: '', displayName: '', username: '', credential: '',
    imapHost: providers[provider].imapHost, imapPort: 993, imapEncryption: 'ssl',
    smtpHost: providers[provider].smtpHost, smtpPort: outlook ? 587 : 465, smtpEncryption: outlook ? 'starttls' : 'ssl'
  };
}

const form = ref(defaults('qq'));
const showCredential = ref(false);
const saving = ref(false);
const testing = ref(false);
const error = ref('');
const testResult = ref<MailConnectionCheck | null>(null);
const busy = computed(() => saving.value || testing.value);
const insecureTransport = computed(() => window.location.protocol === 'http:');
const oauthOnly = computed(() => form.value.provider === 'outlook');
const provider = computed({
  get: () => form.value.provider,
  set: (value: MailProvider) => {
    const { emailAddress, displayName } = form.value;
    form.value = { ...defaults(value), emailAddress, displayName };
    showCredential.value = false;
    clearFeedback();
  }
});
const loginUsername = computed(() => form.value.username || form.value.emailAddress);
const needsCredential = computed(() => {
  const account = props.account;
  const value = form.value;
  return !account || value.provider !== account.provider || value.emailAddress !== account.emailAddress
    || loginUsername.value !== account.username
    || value.imapHost !== account.imapHost || value.imapPort !== account.imapPort || value.imapEncryption !== account.imapEncryption
    || value.smtpHost !== account.smtpHost || value.smtpPort !== account.smtpPort || value.smtpEncryption !== account.smtpEncryption;
});
const emailFormat = /^[^\s@,;<>]+@[^\s@,;<>]+\.[^\s@,;<>]+$/;
const validPort = (value: number) => Number.isInteger(value) && value >= 1 && value <= 65535;
const canSubmit = computed(() => {
  const value = form.value;
  return !props.unavailable && !oauthOnly.value && emailFormat.test(value.emailAddress)
    && (!needsCredential.value || Boolean(value.credential?.trim())) && Boolean(value.imapHost && value.smtpHost)
    && validPort(value.imapPort) && validPort(value.smtpPort);
});

watch(() => [props.open, props.account] as const, ([open, account]) => {
  showCredential.value = false;
  testResult.value = null;
  error.value = '';
  if (!open || !account) {
    form.value = defaults('qq');
    return;
  }
  const { provider, emailAddress, displayName, username, imapHost, imapPort, imapEncryption, smtpHost, smtpPort, smtpEncryption } = account;
  form.value = { provider, emailAddress, displayName, username: username === emailAddress ? '' : username, imapHost, imapPort, imapEncryption, smtpHost, smtpPort, smtpEncryption, credential: '' };
}, { immediate: true });

function clearFeedback() {
  testResult.value = null;
  error.value = '';
}

function payload(): MailAccountInput {
  return { ...form.value, username: loginUsername.value, credential: form.value.credential || undefined };
}

async function testConnection() {
  if (!canSubmit.value || busy.value) return;
  clearFeedback();
  testing.value = true;
  try {
    testResult.value = await mailApi.testAccount({ ...payload(), id: props.account?.id });
  } catch (cause) {
    error.value = mailError(cause, '连接测试失败。');
  } finally {
    testing.value = false;
  }
}

async function save() {
  if (!canSubmit.value || busy.value) return;
  saving.value = true;
  error.value = '';
  try {
    const submitted = payload();
    let result = props.account ? await mailApi.updateAccount(props.account.id, submitted) : await mailApi.createAccount(submitted);
    if (testResult.value?.imap.success && testResult.value.smtp.success) {
      await mailApi.testAccount({ ...submitted, id: result.id, credential: undefined });
      result = (await mailApi.listAccounts()).find(account => account.id === result.id) ?? result;
    }
    form.value.credential = '';
    emit('saved', result);
  } catch (cause) {
    error.value = mailError(cause, '保存邮箱配置失败。');
  } finally {
    saving.value = false;
  }
}
</script>

<template>
  <ProfileDialog :open="open" :title="account ? '编辑邮箱配置' : '添加邮箱账户'" :busy="busy" @close="emit('close')">
    <form id="mail-account-form" class="mail-modal-body" @submit.prevent="save" @input="clearFeedback" @change="clearFeedback">
      <fieldset :disabled="busy">
        <div class="mail-form-grid">
          <label>邮箱服务商<select v-model="provider"><option v-for="item in providerOrder" :key="item" :value="item">{{ providers[item].label }}</option></select></label>
          <label>邮箱地址<input v-model.trim="form.emailAddress" type="email" required autocomplete="off" placeholder="name@example.com" /></label>
          <label>发件人显示名称<input v-model.trim="form.displayName" /></label>
          <label>登录用户名<input v-model.trim="form.username" :placeholder="form.emailAddress || '默认使用邮箱地址'" autocomplete="off" /></label>
        </div>
        <p v-if="oauthOnly" class="mail-note"><AppIcon name="info" :size="15" />Outlook 需要 OAuth 2.0。当前后端尚未接入 OAuth，暂不支持绑定。</p>
        <template v-else>
          <label for="mail-credential">{{ form.provider === 'gmail' ? 'Google 应用专用密码' : '客户端授权码或认证凭证' }}</label>
          <div class="mail-password">
            <input id="mail-credential" v-model="form.credential" :type="showCredential ? 'text' : 'password'" :placeholder="needsCredential ? '输入邮箱服务商提供的凭证' : '留空保留已保存的凭证'" :required="needsCredential" autocomplete="new-password" />
            <button class="icon-button" type="button" :aria-label="showCredential ? '隐藏凭证' : '显示凭证'" @click="showCredential = !showCredential"><AppIcon :name="showCredential ? 'eye-off' : 'eye'" :size="16" /></button>
          </div>
          <p v-if="account && needsCredential" class="mail-note">修改登录信息或服务器配置时，请重新输入认证凭证。</p>
          <p v-if="form.provider === 'gmail'" class="mail-note">仅适用于允许使用应用专用密码的账号。需要 OAuth 的账号暂不支持绑定。</p>
        </template>
        <section class="mail-server-section">
          <div class="mail-section-heading"><h3>IMAP 接收服务</h3></div>
          <div class="mail-form-grid mail-server-grid">
            <label>服务器地址<input v-model.trim="form.imapHost" required placeholder="imap.example.com" /></label>
            <label>端口<input v-model.number="form.imapPort" type="number" required min="1" max="65535" /></label>
            <label>加密方式<select v-model="form.imapEncryption"><option value="ssl">SSL/TLS</option><option value="starttls">STARTTLS</option></select></label>
          </div>
        </section>
        <section class="mail-server-section">
          <div class="mail-section-heading"><h3>SMTP 发件服务</h3></div>
          <div class="mail-form-grid mail-server-grid">
            <label>服务器地址<input v-model.trim="form.smtpHost" required placeholder="smtp.example.com" /></label>
            <label>端口<input v-model.number="form.smtpPort" type="number" required min="1" max="65535" /></label>
            <label>加密方式<select v-model="form.smtpEncryption"><option value="ssl">SSL/TLS</option><option value="starttls">STARTTLS</option></select></label>
          </div>
        </section>
      </fieldset>
      <div v-if="testResult" class="mail-test-result" :class="{ success: testResult.imap.success && testResult.smtp.success }" role="status">
        <div><strong>IMAP</strong><span>{{ testResult.imap.success ? '连接成功' : '连接失败' }} · {{ testResult.imap.message }}</span></div>
        <div><strong>SMTP</strong><span>{{ testResult.smtp.success ? '连接成功' : '连接失败' }} · {{ testResult.smtp.message }}</span></div>
      </div>
      <p v-if="error" class="mail-error" role="alert">{{ error }}</p>
      <p v-if="unavailable" class="mail-note">邮件服务尚未接入后端，暂时无法测试或保存。</p>
      <p v-else-if="insecureTransport" class="mail-note"><AppIcon name="info" :size="15" />当前使用 HTTP，邮箱认证凭证传输没有 TLS 保护。</p>
      <p v-else class="mail-note"><AppIcon name="lock-keyhole" :size="15" />邮箱认证凭证通过 HTTPS 提交并在后端加密保存。</p>
    </form>
    <template #footer>
      <button class="mail-button" type="button" :disabled="!canSubmit || busy" @click="testConnection"><AppIcon name="zap" :size="15" />{{ testing ? '测试中…' : '测试连接' }}</button>
      <button class="mail-button mail-button-primary" type="submit" form="mail-account-form" :disabled="!canSubmit || busy">{{ saving ? '保存中…' : '保存配置' }}</button>
    </template>
  </ProfileDialog>
</template>
