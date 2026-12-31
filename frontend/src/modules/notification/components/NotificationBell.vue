<script setup lang="ts">
import { ref, onMounted, onUnmounted, watch } from 'vue';
import { RouterLink, useRoute, useRouter } from 'vue-router';
import AppIcon from '@/shared/components/AppIcon.vue';
import { useNotificationStore } from '../stores/notification.store';
import { useNotificationDialog } from '../composables/useNotificationDialog';
import { badgeCount, formatNotificationTime, notificationTypes, safeNotificationUrl } from '../utils/notification.utils';
import NotificationEmpty from './NotificationEmpty.vue';

const store = useNotificationStore();
const open = ref(false);
const wrap = ref<HTMLElement | null>(null);
const panel = useNotificationDialog(open, () => { open.value = false; });
const route = useRoute();
watch(() => route.fullPath, () => { open.value = false; });
function outside(event: PointerEvent) { if (!wrap.value?.contains(event.target as Node)) open.value = false; }
const router=useRouter();
async function view(id: string) {
  open.value=false;await store.openDetail(id);
  const path=store.detail?.id===id && safeNotificationUrl(store.detail.actionUrl);
  if(path) { store.closeDetail();await router.push(path); }
}
onMounted(() => document.addEventListener('pointerdown', outside));
onUnmounted(() => document.removeEventListener('pointerdown', outside));
</script>
<template>
  <div ref="wrap" class="nf-bell-wrap">
    <button class="icon-button nf-bell" type="button" :aria-label="`消息通知${store.unreadCount ? `，${store.unreadCount} 条未读` : ''}`" :aria-expanded="open" aria-haspopup="dialog" aria-controls="nf-popover" @click="open = !open"><AppIcon name="bell" :size="19" /><span v-if="store.unreadCount" class="nf-bell-badge">{{ badgeCount(store.unreadCount) }}</span></button>
    <section v-if="open" id="nf-popover" ref="panel" class="nf-popover" role="dialog" aria-label="消息通知" tabindex="-1">
      <header class="nf-popover-header"><strong>消息通知 <span class="nf-count">{{ badgeCount(store.unreadCount) }}</span></strong><button class="nf-text-button" :disabled="!store.unreadCount || store.busy || store.loading" @click="store.markAllAsRead">全部已读</button></header>
      <div class="nf-popover-list" :aria-busy="store.loading">
        <div v-if="store.loading && !store.initialized" class="nf-popover-loading" role="status">正在加载消息…</div>
        <NotificationEmpty v-else-if="store.error" title="消息加载失败" :description="store.error" error><button class="nf-button" :disabled="store.loading" @click="store.refreshNotifications">重试</button></NotificationEmpty>
        <template v-else-if="store.recentNotifications.length"><button v-for="item in store.recentNotifications" :key="item.id" class="nf-preview" :disabled="store.busy" @click="view(item.id)"><span class="nf-type-icon" :class="`nf-type-${item.type}`"><AppIcon :name="notificationTypes[item.type].icon" :size="17" /></span><span class="nf-preview-copy"><strong :class="{ 'is-read': item.read }">{{ item.title }}</strong><small>{{item.summary}}</small><small>{{ notificationTypes[item.type].label }} · {{ formatNotificationTime(item.createdAt,store.timezone) }}</small></span><span v-if="!item.read" class="nf-unread-dot" aria-label="未读"></span></button></template>
        <NotificationEmpty v-else title="消息箱很清爽" description="新的学习动态会出现在这里。" />
      </div>
      <footer class="nf-popover-footer"><RouterLink to="/notifications" @click="open = false">查看全部消息<AppIcon name="arrow" :size="15" /></RouterLink><RouterLink to="/settings?section=notifications" aria-label="消息设置" @click="open = false"><AppIcon name="settings" :size="17" /></RouterLink></footer>
    </section>
  </div>
</template>
