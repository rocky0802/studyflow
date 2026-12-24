<script setup lang="ts">
import { ref } from 'vue';
import ProfileDialog from './ProfileDialog.vue';
import { useUserStore } from '@/modules/auth/stores/user.store';
import { profileApi, requireProfileBackend } from '../api/profile.api';
import { errorText, useProfileUi } from '../composables/useProfileUi';
defineProps<{ open: boolean }>(); const emit = defineEmits<{ close: [] }>(); const ui = useProfileUi(); const user = useUserStore();
const password = ref(''); const email = ref(''); const code = ref(''); const requestId = ref(''); const busy = ref(false); const error = ref('');
function close() { if (busy.value) return; password.value = ''; email.value = ''; code.value = ''; requestId.value = ''; error.value = ''; emit('close'); }
async function submit() {
  if (busy.value) return; error.value = '';
  if (!requestId.value && (!password.value || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email.value.trim()) || email.value.trim().toLowerCase() === user.profile.email.toLowerCase())) { error.value = '请输入当前密码，以及有效且不同于当前地址的新邮箱。'; return; }
  if (requestId.value && !code.value.trim()) { error.value = '请输入新邮箱收到的验证码。'; return; }
  busy.value = true;
  try {
    requireProfileBackend();
    if (!requestId.value) { const challenge = await profileApi.requestEmail({ currentPassword: password.value, newEmail: email.value.trim() }); requestId.value = challenge.requestId; password.value = ''; ui.notify('验证邮件已发送，请在有效期内验证新邮箱'); }
    else { user.updateProfile(await profileApi.confirmEmail({ requestId: requestId.value, code: code.value.trim() })); busy.value = false; close(); ui.notify('登录邮箱已更新'); }
  } catch (e) { error.value = errorText(e); } finally { busy.value = false; }
}
</script>
<template><ProfileDialog :open="open" title="更换登录邮箱" :busy="busy" @close="close"><p class="pf-dialog-description">需先验证当前身份，再验证新邮箱。修改后请使用新邮箱登录。</p><form id="pf-email-change" class="pf-stacked-form" @submit.prevent="submit"><template v-if="!requestId"><label for="pf-verify-password">当前密码<input id="pf-verify-password" v-model="password" type="password" autocomplete="current-password" :disabled="busy" required /></label><label for="pf-new-email">新邮箱地址<input id="pf-new-email" v-model="email" type="email" autocomplete="email" :disabled="busy" required placeholder="输入新的登录邮箱" /></label></template><template v-else><div class="pf-notice">验证邮件已发送至 {{ email }}，请查看邮件获取验证码。</div><label for="pf-email-code">新邮箱验证码<input id="pf-email-code" v-model="code" autocomplete="one-time-code" :disabled="busy" required maxlength="64" /></label></template><p v-if="error" class="pf-field-error" role="alert">{{ error }}</p></form><template #footer><button class="pf-button" type="button" :disabled="busy" @click="close">取消</button><button class="pf-button pf-primary" type="submit" form="pf-email-change" :disabled="busy">{{ busy ? '验证中…' : requestId ? '验证并更换邮箱' : '验证身份并发送邮件' }}</button></template></ProfileDialog></template>
