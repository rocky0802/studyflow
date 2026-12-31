<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { storeToRefs } from 'pinia';
import { RouterLink, RouterView, useRoute, useRouter } from 'vue-router';
import AppIcon from '@/shared/components/AppIcon.vue';
import { storageKeys } from '@/shared/constants/storageKeys';
import { useSettings } from '@/modules/settings/composables/useSettings';
import { useNotificationStore } from '@/modules/notification/stores/notification.store';
import NotificationBell from '@/modules/notification/components/NotificationBell.vue';
import NotificationDetail from '@/modules/notification/components/NotificationDetail.vue';
import NotificationFeedback from '@/modules/notification/components/NotificationFeedback.vue';
import { badgeCount } from '@/modules/notification/utils/notification.utils';
import { useProviderStore } from '@/modules/provider/stores/provider.store';
import { useUserStore } from '@/modules/auth/stores/user.store';
import { clearSession } from '@/modules/auth/composables/clearSession';
import { useRecordingStore } from '@/modules/recording/stores/recording.store';
import { useLearningSession } from '@/modules/dashboard/composables/useLearningSession';
import { logoutSession } from '@/modules/auth/api/auth.api';
import './main-layout.css';
import '@/modules/notification/styles/notification.css';

type IconName = 'grid' | 'check' | 'message' | 'book' | 'mic' | 'scan' | 'note' | 'bot' | 'clock' | 'bell' | 'layers' | 'settings' | 'mail';
type NavigationItem = { label: string; path: string; icon: IconName };
type NavigationGroup = { label: string; items: NavigationItem[] };

const groups: NavigationGroup[] = [
  { label: '学习空间', items: [{ label: '学习工作台', path: '/dashboard', icon: 'grid' }, { label: '学习任务', path: '/learning', icon: 'check' }, { label: 'AI 智能对话', path: '/chat', icon: 'message' }, { label: '个人知识库', path: '/knowledge', icon: 'book' }] },
  { label: 'AI 学习工具', items: [{ label: '智能录音', path: '/recording', icon: 'mic' }, { label: 'OCR 识别', path: '/ocr', icon: 'scan' }, { label: '学习笔记', path: '/notes', icon: 'note' }] },
  { label: '自动化助手', items: [{ label: 'QQ Bot', path: '/bot', icon: 'bot' }, { label: '定时任务', path: '/scheduler', icon: 'clock' }] },
  { label: '消息与通信', items: [{ label: '消息中心', path: '/notifications', icon: 'bell' }, { label: '邮件收发', path: '/mail', icon: 'mail' }] },
  { label: '系统管理', items: [{ label: '模型服务', path: '/providers', icon: 'layers' }, { label: '系统设置', path: '/settings', icon: 'settings' }] }
];

const route = useRoute();
const router = useRouter();
const settingsStore = useSettings();
const { settings } = settingsStore;
const { resolvedTheme } = storeToRefs(settingsStore);
const collapsed = ref(!settings.appearance.sidebarDefaultExpanded);
watch(() => settings.appearance.sidebarDefaultExpanded, expanded => { collapsed.value = !expanded; });
const mobileOpen = ref(false);
const notificationStore = useNotificationStore();
const providerStore = useProviderStore();
void providerStore.initialize();
void notificationStore.initialize(localStorage.getItem(storageKeys.accessToken) || '');
void settingsStore.syncUserLocation().catch(() => {});
const searchQuery = ref('');
const userStore = useUserStore();
const recordingStore = useRecordingStore();
const signingOut = ref(false);
const stopLearningSession = useLearningSession(recordingStore, () => !signingOut.value);
if (route.name !== 'profile') void userStore.initialize();
const { displayName, initials } = storeToRefs(userStore);
const pageTitle = computed(() => String(route.meta.title || '学习工作台'));
const filteredGroups = computed(() => {
  const query = searchQuery.value.trim().toLowerCase();
  if (!query) return groups;
  return groups.map(group => ({ ...group, items: group.items.filter(item => item.label.toLowerCase().includes(query)) })).filter(group => group.items.length);
});

function toggleSidebar() {
  collapsed.value = !collapsed.value;
  settings.appearance.sidebarDefaultExpanded = !collapsed.value;
}

function toggleTheme() {
  settings.appearance.theme = resolvedTheme.value === 'dark' ? 'light' : 'dark';
}

async function logout() {
  if (signingOut.value) return;
  if (recordingStore.status === 'saving') { window.alert('正在保存音频，请等待完成后再退出登录。'); return; }
  if (recordingStore.isLive
    && !window.confirm('当前录音仍在进行。停止并保存录音后退出登录？')) return;
  signingOut.value = true;
  const token = localStorage.getItem(storageKeys.accessToken);
  try {
    if (recordingStore.isLive) await recordingStore.stop();
    if (recordingStore.isLive || recordingStore.recovery || recordingStore.uploading.size) {
      window.alert('录音正在启动、同步或尚未保存。请先返回录音工作台处理，再退出登录。');
      return;
    }
    if (await router.push({ path: '/login', query: { logout: '1', reauth: '1' } })) return;
    stopLearningSession();
    if (token === localStorage.getItem(storageKeys.accessToken)) clearSession();
    if (token) {
      try { await logoutSession(token); }
      catch { window.alert('已退出本地登录，但未能确认服务器撤销会话。请重新登录后检查登录设备。'); }
    }
  } finally {
    signingOut.value = false;
  }
}

function closeOnEscape(event: KeyboardEvent) {
  if (event.key === 'Escape' && !event.defaultPrevented && !document.querySelector('dialog:modal')) mobileOpen.value = false;
}

function syncLocationSession(event: StorageEvent) {
  if (event.key !== storageKeys.accessToken && event.key !== null) return;
  void notificationStore.initialize(localStorage.getItem(storageKeys.accessToken) || '');
  settingsStore.clearLocation();
  void settingsStore.syncUserLocation().catch(() => {});
}

onMounted(() => {
  window.addEventListener('keydown', closeOnEscape);
  window.addEventListener('storage', syncLocationSession);
});

// Dispose shared stores before a replacement layout starts its own requests.
onBeforeUnmount(() => {
  window.removeEventListener('keydown', closeOnEscape);
  window.removeEventListener('storage', syncLocationSession);
  notificationStore.resetNotificationState();
  providerStore.reset();
});
</script>

<template>
  <div class="app-shell" :class="{ 'is-collapsed': collapsed, 'mobile-open': mobileOpen, 'is-chat': route.name === 'chat', 'is-notifications': route.name === 'notifications' }">
    <div class="mobile-backdrop" @click="mobileOpen = false"></div>
    <aside class="app-sidebar" aria-label="主导航">
      <div class="brand-row">
        <RouterLink to="/dashboard" class="brand" aria-label="StudyFlow 学习工作台">
          <span class="brand-mark">S</span>
          <span class="brand-copy"><strong>StudyFlow</strong><small>学流</small></span>
        </RouterLink>
        <button class="icon-button sidebar-toggle" type="button" aria-label="折叠侧栏" @click="toggleSidebar"><AppIcon name="menu" :size="19" /></button>
      </div>

      <div class="sidebar-search" :class="{ 'search-hidden': collapsed }">
        <AppIcon name="search" :size="16" />
        <input v-model="searchQuery" type="search" placeholder="搜索功能" aria-label="搜索功能" />
      </div>

      <nav class="nav-scroll">
        <section v-for="group in filteredGroups" :key="group.label" class="nav-group">
          <p class="nav-group-title">{{ group.label }}</p>
          <RouterLink v-for="item in group.items" :key="item.path" :to="item.path" class="nav-item" :title="collapsed ? item.label : undefined" @click="mobileOpen = false">
            <AppIcon :name="item.icon" :size="18" />
            <span>{{ item.label }}</span>
            <i v-if="item.path === '/notifications' && notificationStore.unreadCount" class="nf-nav-badge" :aria-label="`${notificationStore.unreadCount} 条未读`">{{ badgeCount(notificationStore.unreadCount) }}</i>
          </RouterLink>
        </section>
      </nav>

      <div class="sidebar-user">
        <RouterLink to="/profile" class="user-card" title="个人中心">
          <span class="avatar"><img v-if="userStore.profile.avatar" :src="userStore.profile.avatar" alt="" /><template v-else>{{ initials }}</template></span>
          <span class="user-copy"><strong>{{ displayName }}</strong><small>{{ userStore.profile.email || '个人中心' }}</small></span>
        </RouterLink>
        <button class="logout-button" type="button" :title="collapsed ? '退出登录' : undefined" @click="logout"><AppIcon name="logout" :size="17" /><span>退出登录</span></button>
      </div>
    </aside>

    <div class="app-content">
      <header class="app-header">
        <div class="header-left">
          <button class="icon-button mobile-menu" type="button" aria-label="打开导航" @click="mobileOpen = true"><AppIcon name="menu" :size="20" /></button>
          <div><p class="eyebrow">StudyFlow workspace</p><h1>{{ pageTitle }}</h1></div>
        </div>
        <div class="header-actions">
          <button v-if="recordingStore.isLive" class="global-recording" type="button" @click="router.push('/recording')"><i></i><span>{{ recordingStore.status === 'paused' ? '录音已暂停' : '正在录音' }} · {{ Math.floor(recordingStore.elapsedMs / 60000) }}:{{ String(Math.floor(recordingStore.elapsedMs / 1000) % 60).padStart(2, '0') }}</span><b @click.stop="recordingStore.status === 'paused' ? recordingStore.resume() : recordingStore.pause()">{{ recordingStore.status === 'paused' ? '继续' : '暂停' }}</b></button>
          <button class="icon-button" type="button" :aria-label="resolvedTheme === 'dark' ? '切换浅色模式' : '切换深色模式'" @click="toggleTheme"><AppIcon :name="resolvedTheme === 'dark' ? 'sun' : 'moon'" :size="18" /></button>
          <NotificationBell />
          <RouterLink to="/profile" class="header-avatar" aria-label="个人中心"><img v-if="userStore.profile.avatar" :src="userStore.profile.avatar" alt="" /><template v-else>{{ initials }}</template></RouterLink>
        </div>
      </header>
      <main class="app-main"><RouterView /></main>
    </div>
  </div>
  <NotificationDetail />
  <NotificationFeedback />
</template>
