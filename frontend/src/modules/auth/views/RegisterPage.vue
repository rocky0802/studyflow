<script setup lang="ts">
import { ref } from 'vue';
import { useRouter } from 'vue-router';
import { registerWithEmail } from '../api/auth.api';
import AppIcon from '@/shared/components/AppIcon.vue';
import BrandLogo from '../components/BrandLogo.vue';
import '../styles/login.css';

const router = useRouter();
const username = ref('');
const email = ref('');
const password = ref('');
const confirmPassword = ref('');
const errorMessage = ref('');
const successMessage = ref('');
const isLoading = ref(false);
const showPassword = ref(false);
const showConfirmPassword = ref(false);

async function submit() {
  errorMessage.value = '';
  successMessage.value = '';
  username.value = username.value.trim();
  email.value = email.value.trim().toLowerCase();
  if (username.value.length < 2 || username.value.length > 20 || /[\u0000-\u001f\u007f]/.test(username.value)) {
    errorMessage.value = '用户名需要为 2～20 个字符，不能包含控制字符。';
    return;
  }
  if (password.value.length < 8) {
    errorMessage.value = '密码至少需要 8 位。';
    return;
  }
  if (password.value !== confirmPassword.value) {
    errorMessage.value = '两次输入的密码不一致。';
    return;
  }
  isLoading.value = true;
  try {
    await registerWithEmail({ username: username.value, email: email.value, password: password.value });
    successMessage.value = '注册成功，请返回登录。';
  } catch (error) {
    errorMessage.value = error instanceof Error ? error.message : '注册失败，请稍后重试。';
  } finally {
    isLoading.value = false;
  }
}
</script>

<template>
  <main class="soybean-login">
    <section class="login-panel" aria-labelledby="register-title">
      <div class="login-panel-inner">
        <header class="login-header">
          <BrandLogo />
        </header>
        <main class="login-content">
          <h2 id="register-title">创建你的账号</h2><p class="auth-subtitle">开启你的 AI 智能学习之旅。</p>
          <form class="login-form" @submit.prevent="submit">
            <label class="auth-field-label" for="register-username">用户名</label>
            <div class="login-input"><AppIcon name="user" :size="18" /><input id="register-username" v-model="username" type="text" autocomplete="username" placeholder="请输入用户名" required :disabled="isLoading" /></div><small class="auth-help">用于个人资料及学习空间展示。</small>
            <label class="auth-field-label" for="register-email">邮箱地址</label>
            <div class="login-input"><input id="register-email" v-model="email" type="email" autocomplete="email" placeholder="请输入邮箱" required :disabled="isLoading" /></div>
            <label class="auth-field-label" for="register-password">密码</label>
            <div class="login-input">
              <input id="register-password" v-model="password" :type="showPassword ? 'text' : 'password'" autocomplete="new-password" placeholder="请设置至少 8 位密码" required :disabled="isLoading" />
              <button class="password-toggle" type="button" :aria-label="showPassword ? '隐藏密码' : '显示密码'" @click="showPassword = !showPassword"><AppIcon :name="showPassword ? 'eye-off' : 'eye'" :size="17" /></button>
            </div>
            <label class="auth-field-label" for="register-confirm">确认密码</label>
            <div class="login-input">
              <input id="register-confirm" v-model="confirmPassword" :type="showConfirmPassword ? 'text' : 'password'" autocomplete="new-password" placeholder="请再次输入密码" required :disabled="isLoading" />
              <button class="password-toggle" type="button" :aria-label="showConfirmPassword ? '隐藏密码' : '显示密码'" @click="showConfirmPassword = !showConfirmPassword"><AppIcon :name="showConfirmPassword ? 'eye-off' : 'eye'" :size="17" /></button>
            </div>
            <p v-if="errorMessage" class="form-message form-message-error" role="alert">{{ errorMessage }}</p>
            <p v-if="successMessage" class="form-message form-message-success" role="status">{{ successMessage }}</p>
            <button class="login-submit" type="submit" :disabled="isLoading">{{ isLoading ? '创建中...' : '创建账号' }}</button>
            <button class="register-link" type="button" @click="router.push('/login')">已有账号？立即登录</button>
          </form>
        </main>
      </div>
    </section>
  </main>
</template>
