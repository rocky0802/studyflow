<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { useSettingsStore } from '@/modules/settings/stores/settings.store';
import LoginForm from '../components/LoginForm.vue';
import BrandLogo from '../components/BrandLogo.vue';
import WaveBackground from '../components/WaveBackground.vue';
import '../styles/login.css';

type Locale = 'zh' | 'en';

const settings = useSettingsStore();
const isDark = computed(() => settings.resolvedTheme === 'dark');
const locale = ref<Locale>(localStorage.getItem('studyflow.locale') === 'en' ? 'en' : 'zh');
const isEnglish = computed(() => locale.value === 'en');
const recovery = ref(false);

onMounted(() => {
  const params = new URLSearchParams(window.location.search);
  const token = params.get('token');
  if (token) {
    localStorage.setItem('token', token);
    window.history.replaceState({}, document.title, '/login');
  }
});

function toggleTheme() {
  settings.setTheme(isDark.value ? 'light' : 'dark');
}

function toggleLocale() {
  locale.value = isEnglish.value ? 'zh' : 'en';
  localStorage.setItem('studyflow.locale', locale.value);
}
</script>

<template>
  <main class="soybean-login" :class="{ 'theme-dark': isDark }">
    <WaveBackground />
    <section class="login-panel" aria-labelledby="login-title">
      <div class="login-panel-inner">
        <header class="login-header">
          <BrandLogo />
          <div class="header-actions" aria-label="页面设置">
            <button class="header-action" type="button" :title="isEnglish ? 'Switch theme' : '切换主题'" @click="toggleTheme">
              {{ isDark ? '☾' : '☼' }}
            </button>
            <button class="header-action" type="button" :title="isEnglish ? 'Switch language' : '切换语言'" @click="toggleLocale">
              {{ isEnglish ? '中' : 'EN' }}
            </button>
          </div>
        </header>
        <main class="login-content">
          <h2 id="login-title">{{ recovery ? (isEnglish ? 'Reset password' : '找回密码') : (isEnglish ? 'Welcome back' : '欢迎回来') }}</h2>
          <p v-if="recovery" class="auth-subtitle">{{ isEnglish ? 'Use the verified email on your account.' : '请使用已在个人中心验证的登录邮箱。' }}</p>
          <p v-else class="auth-subtitle">{{ isEnglish ? 'Sign in to continue learning efficiently.' : '登录你的账号，继续高效学习。' }}</p>
          <LoginForm :locale="locale" @recovery="recovery = $event" />
        </main>
      </div>
    </section>
  </main>
</template>
