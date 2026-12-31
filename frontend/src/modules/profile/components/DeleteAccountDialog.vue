<script setup lang="ts">
import { ref } from 'vue';
import ProfileDialog from './ProfileDialog.vue';
import { profileApi } from '../api/profile.api';
import { useAccountChange } from '../composables/useAccountChange';
import { errorText } from '../composables/useProfileUi';

defineProps<{ open: boolean }>();
const emit = defineEmits<{ close: [] }>();
const account = useAccountChange();
const password = ref('');
const confirmation = ref('');
const requestId = ref('');
const error = ref('');
const busy = ref(false);

async function submit() {
  if (busy.value) return;
  busy.value = true;
  error.value = '';
  try {
    account.check();
    if (!requestId.value) {
      if (!password.value) throw new Error('请输入当前密码以验证身份。');
      const result = await profileApi.requestDeletion(password.value);
      password.value = '';
      requestId.value = result.requestId;
    } else {
      if (confirmation.value !== '注销账号') throw new Error('请输入“注销账号”以确认。');
      await profileApi.confirmDeletion(requestId.value, confirmation.value);
      await account.signOut('deletion');
    }
  } catch (e) { error.value = errorText(e); }
  finally { busy.value = false; }
}
</script>
<template>
  <ProfileDialog :open="open" title="申请注销账号" :busy="busy" @close="emit('close')">
    <div class="pf-notice pf-error">确认后账号立即停用并等待处理，所有设备退出登录，定时任务暂停，QQ 绑定解除。学习数据和本机录音不会自动删除。请先导出重要数据并停止 QQ 机器人。</div>
    <form id="pf-delete-account" class="pf-stacked-form" @submit.prevent="submit">
      <label v-if="!requestId" for="pf-delete-password">当前密码<input id="pf-delete-password" v-model="password" type="password" autocomplete="current-password" required :disabled="busy" /></label>
      <label v-else for="pf-delete-confirm">请在 5 分钟内输入“注销账号”以确认<input id="pf-delete-confirm" v-model="confirmation" autocomplete="off" required :disabled="busy" /></label>
      <p v-if="error" class="pf-field-error" role="alert">{{ error }}</p>
    </form>
    <template #footer>
      <button class="pf-button" type="button" :disabled="busy" @click="emit('close')">取消</button>
      <button class="pf-button pf-danger-solid" form="pf-delete-account" type="submit" :disabled="busy">{{ busy ? '提交中…' : requestId ? '确认停用并申请注销' : '验证身份' }}</button>
    </template>
  </ProfileDialog>
</template>
