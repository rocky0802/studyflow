import { createRouter, createWebHistory } from 'vue-router';
import { useSettingsStore } from '@/modules/settings/stores/settings.store';

export const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes: [
    { path: '/', redirect: '/login' },
    { path: '/login', name: 'login', component: () => import('@/modules/auth/views/LoginPage.vue'), meta: { guestOnly: true } },
    { path: '/register', name: 'register', component: () => import('@/modules/auth/views/RegisterPage.vue'), meta: { guestOnly: true } },
    { path: '/dashboard', name: 'dashboard', component: () => import('@/modules/dashboard/views/DashboardPage.vue'), meta: { requiresAuth: true, title: '学习工作台' } },
    { path: '/learning', name: 'learning', component: () => import('@/modules/learning/LearningPage.vue'), meta: { requiresAuth: true, title: '学习任务' } },
    { path: '/chat', name: 'chat', component: () => import('@/modules/chat/views/ChatPage.vue'), meta: { requiresAuth: true, title: 'AI 智能对话' } },
    { path: '/ocr', name: 'ocr', component: () => import('@/modules/ocr/views/OcrView.vue'), meta: { requiresAuth: true, title: 'OCR 识别' } },
    { path: '/settings', name: 'settings', component: () => import('@/modules/settings/views/SettingsView.vue'), meta: { requiresAuth: true, title: '系统设置' } },
    { path: '/profile', name: 'profile', component: () => import('@/modules/profile/views/ProfileView.vue'), meta: { requiresAuth: true, title: '个人中心' } },
    { path: '/providers', name: 'providers', component: () => import('@/modules/provider/views/ProviderView.vue'), meta: { requiresAuth: true, title: '模型服务' } },
    { path: '/notifications', name: 'notifications', component: () => import('@/modules/notification/views/NotificationView.vue'), meta: { requiresAuth: true, title: '消息中心' } },
    { path: '/mail', name: 'mail', component: () => import('@/modules/mail/views/MailView.vue'), meta: { requiresAuth: true, title: '邮件收发' } },
    { path: '/scheduler', name: 'scheduler', component: () => import('@/modules/tasks/views/ScheduledTasksView.vue'), meta: { requiresAuth: true, title: '定时任务' } },
    { path: '/bot', name: 'bot', component: () => import('@/modules/qq-bot/views/QQBotView.vue'), meta: { requiresAuth: true, title: 'QQ Bot' } },
    { path: '/knowledge', name: 'knowledge', component: () => import('@/modules/knowledge/views/KnowledgeListView.vue'), meta: { requiresAuth: true, title: '个人知识库' } },
    { path: '/knowledge/:knowledgeId', name: 'knowledge-detail', component: () => import('@/modules/knowledge/views/KnowledgeDetailView.vue'), meta: { requiresAuth: true, title: '知识库详情' } },
    { path: '/notes', name: 'notes', component: () => import('@/modules/notes/views/NotesView.vue'), meta: { requiresAuth: true, title: '学习笔记' } },
    { path: '/notes/:noteId', name: 'note-detail', component: () => import('@/modules/notes/views/NotesView.vue'), meta: { requiresAuth: true, title: '学习笔记' } },
    { path: '/recording/:recordingId', name: 'recording-detail', component: () => import('@/modules/recording/views/RecordingView.vue'), meta: { requiresAuth: true, title: '录音详情' } },
    { path: '/recording', name: 'recording', component: () => import('@/modules/recording/views/RecordingView.vue'), meta: { requiresAuth: true, title: '智能录音' } },
    { path: '/:pathMatch(.*)*', redirect: '/login' }
  ]
});

router.beforeEach((to) => {
  const isAuthenticated = Boolean(localStorage.getItem('token'));
  if (to.meta.requiresAuth && !isAuthenticated) return { name: 'login' };
  if (to.meta.guestOnly && isAuthenticated && !(to.name === 'login' && to.query.reauth === '1')) return useSettingsStore().settings.general.defaultHome;
  return true;
});

router.afterEach((to) => {
  if (to.meta.requiresAuth) localStorage.setItem('studyflow.last-page.v1', to.fullPath);
});
