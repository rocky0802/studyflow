<script setup lang="ts">
import { computed } from 'vue';
import { useRouter } from 'vue-router';
import { useLogin } from '../composables/useLogin';
import AppIcon from '@/shared/components/AppIcon.vue';

const props = withDefaults(defineProps<{ locale?: 'zh' | 'en' }>(), { locale: 'zh' });
const isEnglish = computed(() => props.locale === 'en');
const router = useRouter();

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
</script>

<template>
  <form class="login-form" @submit.prevent="submit">
    <label class="auth-field-label" for="user-email">{{ isEnglish ? 'Email address' : '邮箱地址' }}</label>
    <div class="login-input">
      <AppIcon name="mail" :size="18" />
      <input id="user-email" v-model="email" type="email" autocomplete="email" name="email" :placeholder="isEnglish ? 'Enter your email' : '请输入邮箱地址'" required :disabled="isLoading" />
    </div>

    <label class="auth-field-label" for="password">{{ isEnglish ? 'Password' : '密码' }}</label>
    <div class="login-input">
      <AppIcon name="lock-keyhole" :size="18" />
      <input id="password" v-model="password" :type="showPassword ? 'text' : 'password'" autocomplete="current-password" name="password" :placeholder="isEnglish ? 'Enter password' : '请输入密码'" required :disabled="isLoading" />
      <button class="password-toggle" type="button" :aria-label="showPassword ? (isEnglish ? 'Hide password' : '隐藏密码') : (isEnglish ? 'Show password' : '显示密码')" :disabled="isLoading" @click="showPassword = !showPassword">
        <AppIcon :name="showPassword ? 'eye-off' : 'eye'" :size="17" />
      </button>
    </div>

    <div class="login-options">
      <label class="remember-me"><input v-model="rememberMe" type="checkbox" /><span>{{ isEnglish ? 'Remember email' : '记住邮箱' }}</span></label>
      <button class="link-button" type="button">{{ isEnglish ? 'Forgot password?' : '忘记密码?' }}</button>
    </div>

    <p v-if="errorMessage" class="form-message form-message-error" role="alert">{{ errorMessage }}</p>
    <p v-if="successMessage" class="form-message form-message-success" role="status">{{ successMessage }}</p>

    <button class="login-submit" type="submit" :disabled="isLoading">{{ isLoading ? (isEnglish ? 'Signing in...' : '登录中...') : (isEnglish ? 'Sign in' : '登录') }}</button>

    <button class="register-link" type="button" @click="router.push('/register')">
      {{ isEnglish ? 'Register with email' : '邮箱注册' }}
    </button>

  </form>
</template>
