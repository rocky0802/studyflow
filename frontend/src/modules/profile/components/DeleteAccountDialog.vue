<script setup lang="ts">
import { ref } from 'vue';
import { useRouter } from 'vue-router';
import ProfileDialog from './ProfileDialog.vue';
import { profileApi, requireProfileBackend } from '../api/profile.api';
import { errorText } from '../composables/useProfileUi';
import { storageKeys } from '@/shared/constants/storageKeys';
import { useUserStore } from '@/modules/auth/stores/user.store';
import { useLearningProfileStore } from '../composables/useLearningProfile';
defineProps<{ open: boolean }>(); const emit = defineEmits<{ close: [] }>(); const router = useRouter();
const password = ref(''); const confirmation = ref(''); const requestId = ref(''); const error = ref(''); const busy = ref(false);
function close() { if (busy.value) return; password.value = ''; confirmation.value = ''; requestId.value = ''; error.value = ''; emit('close'); }
async function submit() {
  if (busy.value) return;
  if (!requestId.value && !password.value) { error.value = '请输入当前密码以验证身份。'; return; }
  if (requestId.value && confirmation.value !== '注销账号') { error.value = '请输入“注销账号”以主动确认。'; return; }
  busy.value = true; error.value = '';
  try {
    requireProfileBackend();
    if (!requestId.value) { const result = await profileApi.requestDeletion(password.value); requestId.value = result.requestId; password.value = ''; }
    else { await profileApi.confirmDeletion(requestId.value, confirmation.value); useUserStore().reset(); useLearningProfileStore().reset(); localStorage.removeItem(storageKeys.accessToken); localStorage.removeItem(storageKeys.refreshToken); sessionStorage.removeItem(storageKeys.userDisplayName); sessionStorage.removeItem('studyflow.user.email'); sessionStorage.removeItem('studyflow.user.id'); await router.replace('/login'); }
  } catch (e) { error.value = errorText(e); } finally { busy.value = false; }
}
</script>
<template><ProfileDialog :open="open" title="申请注销账户" :busy="busy" @close="close"><div class="pf-notice pf-error">注销将删除账户及其关联的学习数据，并撤销第三方绑定与有效登录会话。此操作无法恢复，请先导出重要数据。</div><form id="pf-delete-account" class="pf-stacked-form" @submit.prevent="submit"><label v-if="!requestId" for="pf-delete-password">验证当前身份<input id="pf-delete-password" v-model="password" type="password" autocomplete="current-password" placeholder="输入当前密码" required :disabled="busy" /></label><label v-else for="pf-delete-confirm">输入“注销账号”以确认<input id="pf-delete-confirm" v-model="confirmation" autocomplete="off" placeholder="注销账号" required :disabled="busy" /></label><p v-if="error" class="pf-field-error" role="alert">{{ error }}</p></form><template #footer><button class="pf-button" type="button" :disabled="busy" @click="close">取消</button><button class="pf-button pf-danger-solid" form="pf-delete-account" type="submit" :disabled="busy">{{ busy ? '提交中…' : requestId ? '确认注销账户' : '验证身份' }}</button></template></ProfileDialog></template>
