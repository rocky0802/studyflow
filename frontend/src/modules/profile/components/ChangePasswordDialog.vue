<script setup lang="ts">
import { reactive, ref } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import ProfileDialog from './ProfileDialog.vue';
import { profileApi } from '../api/profile.api';
import { errorText } from '../composables/useProfileUi';
import { useAccountChange } from '../composables/useAccountChange';
defineProps<{ open: boolean }>(); const emit = defineEmits<{ close: [] }>(); const account = useAccountChange();
const form = reactive({ currentPassword: '', newPassword: '', confirmPassword: '' });
const fields = [{ id: 'currentPassword', label: '当前密码', autocomplete: 'current-password' }, { id: 'newPassword', label: '新密码', autocomplete: 'new-password' }, { id: 'confirmPassword', label: '确认新密码', autocomplete: 'new-password' }] as const;
const visible = reactive({ currentPassword: false, newPassword: false, confirmPassword: false }); const busy = ref(false); const error = ref('');
function close() { if (busy.value) return; Object.assign(form, { currentPassword: '', newPassword: '', confirmPassword: '' }); Object.assign(visible, { currentPassword: false, newPassword: false, confirmPassword: false }); error.value = ''; emit('close'); }
async function submit() {
  if (busy.value) return; error.value = '';
  if (!form.currentPassword) { error.value = '请输入当前密码。'; return; }
  if (form.newPassword.length < 8) { error.value = '新密码至少需要 8 个字符，与注册规则一致。'; return; }
  if (form.newPassword === form.currentPassword) { error.value = '新密码不能与当前密码相同。'; return; }
  if (form.confirmPassword !== form.newPassword) { error.value = '两次新密码输入不一致。'; return; }
  busy.value = true;
  try {
    account.check();
    await profileApi.changePassword({ currentPassword: form.currentPassword, newPassword: form.newPassword });
    await account.signOut('password');
  }
  catch (e) { error.value = errorText(e); } finally { busy.value = false; }
}
</script>
<template><ProfileDialog :open="open" title="修改登录密码" :busy="busy" @close="close"><p class="pf-dialog-description">定期更新密码，有助于保障你的账户安全。</p><form id="pf-password-form" class="pf-stacked-form" @submit.prevent="submit"><label v-for="field in fields" :key="field.id" :for="`pf-${field.id}`">{{ field.label }}<div class="pf-input-icon"><input :id="`pf-${field.id}`" v-model="form[field.id]" :type="visible[field.id] ? 'text' : 'password'" :autocomplete="field.autocomplete" :placeholder="field.id === 'newPassword' ? '至少 8 个字符' : '请输入' + field.label" :disabled="busy" required /><button class="icon-button" type="button" :title="visible[field.id] ? '隐藏密码' : '显示密码'" :aria-label="visible[field.id] ? '隐藏' + field.label : '显示' + field.label" @click="visible[field.id] = !visible[field.id]"><AppIcon :name="visible[field.id] ? 'eye-off' : 'eye'" :size="16" /></button></div></label><p v-if="error" class="pf-field-error" role="alert">{{ error }}</p></form><template #footer><button class="pf-button" type="button" :disabled="busy" @click="close">取消</button><button class="pf-button pf-primary" form="pf-password-form" type="submit" :disabled="busy">{{ busy ? '提交中…' : '更新密码' }}</button></template></ProfileDialog></template>
