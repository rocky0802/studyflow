<script setup lang="ts">
import { formatBusinessTime } from '../../../shared/utils/businessTime';
import { onMounted, ref } from 'vue';
import { chatApi, type MailGrantView } from '@/modules/chat/api/chat.api';
import SettingsSection from './SettingsSection.vue';
import SettingsItem from './SettingsItem.vue';

const mail = ref<MailGrantView>();
const form = ref({accountId:'', recipient:'', intervalMinutes:60, hours:1});
const authorizing = ref(false), mailMessage = ref('');
async function authorization(action:'load'|'grant'|'revoke') {
  if (authorizing.value) return;
  authorizing.value = true;
  mailMessage.value = '';
  try {
    mail.value = await (action==='load' ? chatApi.mailGrant() : action==='grant' ? chatApi.grant(form.value) : chatApi.revoke());
    const grant = mail.value.grant;
    form.value.accountId = grant?.accountId || mail.value.accounts[0]?.id || '';
    form.value.recipient = grant?.recipient || '';
    form.value.intervalMinutes = grant?.intervalMinutes || 60;
  } catch (e) { mailMessage.value = (e as Error).message; }
  finally { authorizing.value = false; }
}
onMounted(() => authorization('load'));
</script>

<template>
  <SettingsSection title="邮件自动发送授权" description="默认逐封确认。仅授权一对地址，不允许附件、抄送或群发。模型生成的内容仍需确认。">
    <template v-if="mail">
      <SettingsItem v-if="mail.grant" :title="`${mail.grant.sender} → ${mail.grant.recipient}`" :description="`每 ${mail.grant.intervalMinutes} 分钟至多一次，${formatBusinessTime(mail.grant.expiresAt)} 到期`">
        <button type="button" class="secondary-button" :disabled="authorizing" @click="authorization('revoke')">撤销授权</button>
      </SettingsItem>
      <form v-else-if="mail.accounts.length" @submit.prevent="authorization('grant')">
        <fieldset :disabled="authorizing">
          <SettingsItem title="发件账户" description="仅限本账号已绑定邮箱。"><select v-model="form.accountId" aria-label="授权发件账户" required><option v-for="a in mail.accounts" :key="a.id" :value="a.id">{{ a.address }}</option></select></SettingsItem>
          <SettingsItem title="唯一收件人" description="仅以下格式可自动发送：发送邮件给 地址，主题：标题，正文：内容"><input v-model.trim="form.recipient" type="email" required maxlength="254" aria-label="唯一收件人" /></SettingsItem>
          <SettingsItem title="最小间隔（分钟）" description="1 至 1440 分钟"><input v-model.number="form.intervalMinutes" required type="number" min="1" max="1440" aria-label="最小间隔" /></SettingsItem>
          <SettingsItem title="有效期（小时）" description="最长 7 天，可随时撤销。"><input v-model.number="form.hours" required type="number" min="1" max="168" aria-label="授权有效期" /></SettingsItem>
          <button type="submit" class="secondary-button">授权范围内自动发送</button>
        </fieldset>
      </form>
      <RouterLink v-else to="/mail" class="inline-link">先绑定发件账户</RouterLink>
    </template>
    <button v-else-if="!authorizing" type="button" class="secondary-button" @click="authorization('load')">重试加载授权</button>
    <p role="status">{{ authorizing?'正在处理…':mailMessage }}</p>
  </SettingsSection>
</template>

<style scoped>
fieldset{border:0;padding:0;margin:0;min-width:0}p:empty{display:none}p{overflow-wrap:anywhere}input,select{max-width:100%}
</style>
