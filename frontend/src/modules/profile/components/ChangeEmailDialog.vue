<script setup lang="ts">
import { ref } from 'vue';
import { useUserStore } from '@/modules/auth/stores/user.store';
import { profileApi } from '../api/profile.api';
import { useAccountChange } from '../composables/useAccountChange';
import { errorText, useProfileUi } from '../composables/useProfileUi';
import ProfileDialog from './ProfileDialog.vue';

const props = defineProps<{ open: boolean; verifyOnly: boolean }>();
const emit = defineEmits<{ close: [] }>();
const ui = useProfileUi();
const user = useUserStore();
const account = useAccountChange();
const password = ref('');
const email = ref(props.verifyOnly ? user.profile.email : '');
const code = ref('');
const requestId = ref('');
const busy = ref(false);
const error = ref('');

function restart() {
  requestId.value = code.value = error.value = '';
}

async function submit() {
  if (busy.value) return;
  error.value = '';
  busy.value = true;
  try {
    account.check(!props.verifyOnly);
    if (!requestId.value) {
      if (!props.verifyOnly && (!password.value || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email.value.trim())
          || email.value.trim().toLowerCase() === user.profile.email.toLowerCase())) {
        throw new Error('请输入当前密码，以及有效且不同于当前地址的新邮箱。');
      }
      const challenge = props.verifyOnly ? await profileApi.requestEmailVerification()
        : await profileApi.requestEmail({ currentPassword: password.value, newEmail: email.value.trim() });
      password.value = '';
      requestId.value = challenge.requestId;
      return;
    }
    if (!/^\d{6}$/.test(code.value)) throw new Error('请输入 6 位数字验证码。');
    const body = { requestId: requestId.value, code: code.value };
    if (props.verifyOnly) {
      const profile = await profileApi.verifyEmail(body);
      if (!account.current()) return;
      user.updateProfile(profile);
      ui.notify('登录邮箱已验证');
      emit('close');
    } else {
      await profileApi.confirmEmail(body);
      await account.signOut('email');
    }
  } catch (e) { error.value = errorText(e); }
  finally { busy.value = false; }
}
</script>
<template>
  <ProfileDialog :open="open" :title="verifyOnly ? '验证登录邮箱' : '更换登录邮箱'" :busy="busy" @close="emit('close')">
    <p class="pf-dialog-description">{{ verifyOnly ? `向 ${email} 发送验证码，验证当前登录邮箱。` : '先验证当前密码，再验证新邮箱。更换后所有设备均需重新登录。' }}</p>
    <form id="pf-email-change" class="pf-stacked-form" @submit.prevent="submit">
      <template v-if="requestId">
        <div class="pf-notice">验证码已发送至 {{ email }}，10 分钟内有效。若未收到，请在 1 分钟后重新申请。</div>
        <label for="pf-email-code">邮箱验证码<input id="pf-email-code" v-model="code" inputmode="numeric" autocomplete="one-time-code" :disabled="busy" required maxlength="6" /></label>
        <button type="button" class="pf-button" :disabled="busy" @click="restart">返回重新申请</button>
      </template>
      <template v-else-if="!verifyOnly">
        <label for="pf-verify-password">当前密码<input id="pf-verify-password" v-model="password" type="password" autocomplete="current-password" :disabled="busy" required /></label>
        <label for="pf-new-email">新邮箱地址<input id="pf-new-email" v-model.trim="email" type="email" autocomplete="email" :disabled="busy" required /></label>
      </template>
      <p v-if="error" class="pf-field-error" role="alert">{{ error }}</p>
    </form>
    <template #footer>
      <button class="pf-button" type="button" :disabled="busy" @click="emit('close')">取消</button>
      <button class="pf-button pf-primary" type="submit" form="pf-email-change" :disabled="busy">{{ busy ? '提交中…' : requestId ? (verifyOnly ? '确认验证' : '验证并更换邮箱') : (verifyOnly ? '发送验证码' : '验证身份并发送邮件') }}</button>
    </template>
  </ProfileDialog>
</template>
