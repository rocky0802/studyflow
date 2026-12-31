<script setup lang="ts">
import { computed, ref } from 'vue';
import { resetPassword } from '../api/auth.api';
import { useRouter } from 'vue-router';
import { useLogin } from '../composables/useLogin';
import AppIcon from '@/shared/components/AppIcon.vue';

const props = withDefaults(defineProps<{ locale?: 'zh' | 'en' }>(), { locale: 'zh' });
const isEnglish = computed(() => props.locale === 'en');
const router = useRouter();
const emit = defineEmits<{ recovery: [active: boolean] }>();
const step = ref<'login' | 'request' | 'confirm'>('login');
const code = ref('');

const {
  errorMessage,
  isLoading,
  password,
  rememberMe,
  showPassword,
  successMessage,
  submit,
  email
} = useLogin();

function switchStep(next: typeof step.value) {
  step.value = next;
  code.value = password.value = errorMessage.value = successMessage.value = '';
  showPassword.value = false;
  emit('recovery', next !== 'login');
}

async function recover(resend = false) {
  if (isLoading.value) return;
  isLoading.value = true;
  errorMessage.value = successMessage.value = '';
  try {
    const address = email.value.trim();
    if (step.value === 'request' || resend) {
      await resetPassword({ email: address });
      switchStep('confirm');
      successMessage.value = isEnglish.value ? 'If verified, this address will receive a code valid for 10 minutes. Wait a minute before resending.' : '若该邮箱已验证，将收到 10 分钟内有效的验证码。请间隔 1 分钟再重发。';
    } else {
      if (password.value.length < 8 || new TextEncoder().encode(password.value).length > 72) {
        throw new Error(isEnglish.value ? 'Use at least 8 characters and at most 72 UTF-8 bytes.' : '密码至少 8 个字符，UTF-8 编码后不得超过 72 字节。');
      }
      await resetPassword({ email: address, code: code.value, newPassword: password.value });
      switchStep('login');
      successMessage.value = isEnglish.value ? 'Password reset. Sign in with your new password.' : '密码已重置，所有设备已退出。请用新密码登录。';
    }
  } catch (error) {
    errorMessage.value = error instanceof Error ? error.message : (isEnglish.value ? 'Please try again.' : '请稍后重试。');
  } finally {
    isLoading.value = false;
  }
}
</script>

<template>
  <form class="login-form" @submit.prevent="step === 'login' ? submit() : recover()">
    <label class="auth-field-label" for="user-email">{{ isEnglish ? 'Email address' : '邮箱地址' }}</label>
    <div class="login-input">
      <AppIcon name="mail" :size="18" />
      <input id="user-email" v-model="email" type="email" autocomplete="email" name="email" :placeholder="isEnglish ? 'Enter your email' : '请输入邮箱地址'" required :disabled="isLoading" :readonly="step === 'confirm'" />
    </div>

    <template v-if="step === 'confirm'">
      <label class="auth-field-label" for="reset-code">{{ isEnglish ? 'Verification code' : '邮箱验证码' }}</label>
      <div class="login-input">
        <AppIcon name="mail" :size="18" />
        <input id="reset-code" v-model="code" inputmode="numeric" autocomplete="one-time-code" pattern="[0-9]{6}" maxlength="6" :placeholder="isEnglish ? '6 digits' : '请输入 6 位数字'" required :disabled="isLoading" />
      </div>
      <div class="login-options">
        <button type="button" class="link-button" :disabled="isLoading" @click="switchStep('request')">{{ isEnglish ? 'Change email' : '更换邮箱' }}</button>
        <button type="button" class="link-button" :disabled="isLoading" @click="recover(true)">{{ isEnglish ? 'Resend code' : '重新发送' }}</button>
      </div>
    </template>
    <label v-if="step !== 'request'" class="auth-field-label" for="password">{{ step === 'confirm' ? (isEnglish ? 'New password' : '新密码') : (isEnglish ? 'Password' : '密码') }}</label>
    <div v-if="step !== 'request'" class="login-input">
      <AppIcon name="lock-keyhole" :size="18" />
      <input id="password" v-model="password" :type="showPassword ? 'text' : 'password'" :autocomplete="step === 'login' ? 'current-password' : 'new-password'" name="password" :placeholder="step === 'confirm' ? (isEnglish ? 'At least 8 characters' : '至少 8 个字符') : (isEnglish ? 'Enter password' : '请输入密码')" required :disabled="isLoading" />
      <button class="password-toggle" type="button" :aria-label="showPassword ? (isEnglish ? 'Hide password' : '隐藏密码') : (isEnglish ? 'Show password' : '显示密码')" :disabled="isLoading" @click="showPassword = !showPassword">
        <AppIcon :name="showPassword ? 'eye-off' : 'eye'" :size="17" />
      </button>
    </div>

    <div v-if="step === 'login'" class="login-options">
      <label class="remember-me"><input v-model="rememberMe" type="checkbox" /><span>{{ isEnglish ? 'Remember email' : '记住邮箱' }}</span></label>
      <button class="link-button" type="button" :disabled="isLoading" @click="switchStep('request')">{{ isEnglish ? 'Forgot password?' : '忘记密码?' }}</button>
    </div>

    <p v-if="errorMessage" class="form-message form-message-error" role="alert">{{ errorMessage }}</p>
    <p v-if="successMessage" class="form-message form-message-success" role="status">{{ successMessage }}</p>

    <button v-if="step === 'login'" class="login-submit" type="submit" :disabled="isLoading">{{ isLoading ? (isEnglish ? 'Signing in...' : '登录中...') : (isEnglish ? 'Sign in' : '登录') }}</button>
    <button v-else class="login-submit" type="submit" :disabled="isLoading">{{ isLoading ? (isEnglish ? 'Please wait...' : '处理中...') : step === 'request' ? (isEnglish ? 'Send code' : '发送验证码') : (isEnglish ? 'Reset password' : '重置密码') }}</button>

    <button v-if="step === 'login'" class="register-link" type="button" @click="router.push('/register')">
      {{ isEnglish ? 'Register with email' : '邮箱注册' }}
    </button>
    <button v-else type="button" class="register-link" :disabled="isLoading" @click="switchStep('login')">{{ isEnglish ? 'Back to sign in' : '返回登录' }}</button>

  </form>
</template>
