import { ref } from 'vue';
import { useRouter } from 'vue-router';
import { loginWithPassword } from '../api/auth.api';
import { storageKeys } from '@/shared/constants/storageKeys';
import { useSettingsStore } from '@/modules/settings/stores/settings.store';
import { useUserStore } from '../stores/user.store';
import { useLearningProfileStore } from '@/modules/profile/composables/useLearningProfile';

export function useLogin() {
  const router = useRouter();
  const settings = useSettingsStore();
  const savedEmail = localStorage.getItem(storageKeys.rememberedUserName) || '';
  const email = ref(savedEmail);
  const password = ref('');
  const rememberMe = ref(Boolean(savedEmail));
  const showPassword = ref(false);
  const isLoading = ref(false);
  const errorMessage = ref('');
  const change = router.currentRoute.value.query.change;
  const successMessage = ref(change === 'password' ? '密码已更新，请使用新密码登录。'
    : change === 'email' ? '登录邮箱已更新，请使用新邮箱登录。'
    : change === 'deletion' ? '注销申请已提交，账号已停用，等待处理。' : '');

  async function submit() {
    if (isLoading.value) return;

    errorMessage.value = '';
    successMessage.value = '';
    isLoading.value = true;

    try {
      const credentials = await loginWithPassword({
        email: email.value.trim(),
        password: password.value
      });

      localStorage.setItem(storageKeys.accessToken, credentials.token);
      useUserStore().authenticate(credentials);
      useLearningProfileStore().reset();
      settings.clearLocation();
      if (credentials.refreshToken) {
        localStorage.setItem(storageKeys.refreshToken, credentials.refreshToken);
      } else {
        localStorage.removeItem(storageKeys.refreshToken);
      }

      if (rememberMe.value) {
        localStorage.setItem(storageKeys.rememberedUserName, email.value.trim());
      } else {
        localStorage.removeItem(storageKeys.rememberedUserName);
      }

      successMessage.value = '登录成功，认证信息已保存。';
      const savedPage = localStorage.getItem('studyflow.last-page.v1');
      const nextPage = settings.settings.general.restoreLastPage && savedPage?.startsWith('/') ? savedPage : settings.settings.general.defaultHome;
      await router.push(nextPage);
    } catch (error) {
      errorMessage.value = error instanceof Error ? error.message : '登录失败，请稍后重试。';
    } finally {
      isLoading.value = false;
    }
  }

  return {
    errorMessage,
    isLoading,
    password,
    rememberMe,
    showPassword,
    successMessage,
    submit,
    email
  };
}
