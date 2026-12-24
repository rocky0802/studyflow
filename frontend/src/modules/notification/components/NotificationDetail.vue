<script setup lang="ts">
import { storeToRefs } from 'pinia';
import { watch, onUnmounted } from 'vue';
import { RouterLink } from 'vue-router';
import AppIcon from '@/shared/components/AppIcon.vue';
import { useNotificationStore } from '../stores/notification.store';
import { useNotificationDialog } from '../composables/useNotificationDialog';
import { notificationLevels, notificationTypes, safeNotificationUrl } from '../utils/notification.utils';
import NotificationEmpty from './NotificationEmpty.vue';

const store = useNotificationStore();
const { detailOpen } = storeToRefs(store);
const panel = useNotificationDialog(detailOpen, store.closeDetail);
let oldOverflow = '';
watch(detailOpen, value => {
  if (value) { oldOverflow = document.body.style.overflow; document.body.style.overflow = 'hidden'; }
  else document.body.style.overflow = oldOverflow;
});
onUnmounted(() => { if (detailOpen.value) document.body.style.overflow = oldOverflow; });
</script>
<template>
  <Teleport to="body">
    <div v-if="store.detailOpen" class="nf-overlay" @click.self="store.closeDetail">
      <section ref="panel" class="nf-drawer" role="dialog" aria-modal="true" aria-labelledby="nf-detail-title" tabindex="-1" :aria-busy="store.detailLoading">
        <header class="nf-drawer-top"><span><AppIcon name="bell" :size="17" />消息详情</span><button class="icon-button" type="button" aria-label="关闭消息详情" @click="store.closeDetail"><AppIcon name="close" /></button></header>
        <div v-if="store.detailLoading" class="nf-detail-body" role="status" aria-label="正在加载消息详情"><div v-for="n in 5" :key="n" class="nf-skeleton-line"></div></div>
        <NotificationEmpty v-else-if="store.detailError" title="暂时无法打开消息" :description="store.detailError" error><button class="nf-button" @click="store.closeDetail">返回消息列表</button></NotificationEmpty>
        <div v-else-if="store.detail" class="nf-detail-body">
          <div class="nf-detail-labels"><span class="nf-type-icon" :class="`nf-type-${store.detail.type}`"><AppIcon :name="notificationTypes[store.detail.type].icon" :size="22" /></span><span>{{ notificationTypes[store.detail.type].label }}</span><span class="nf-level" :class="`nf-level-${store.detail.level}`">{{ notificationLevels[store.detail.level] }}</span></div>
          <h2 id="nf-detail-title">{{ store.detail.title }}</h2>
          <dl class="nf-detail-meta"><div><dt>消息来源</dt><dd>{{ store.detail.source || 'StudyFlow' }}</dd></div><div><dt>创建时间</dt><dd><time :datetime="store.detail.createdAt">{{ new Date(store.detail.createdAt).toLocaleString() }}</time></dd></div><div><dt>消息状态</dt><dd>{{ store.detail.read ? '已读' : '未读' }}</dd></div></dl>
          <p class="nf-detail-content">{{ store.detail.content }}</p>
          <p v-if="store.demoMode" class="nf-detail-note"><AppIcon name="info" :size="16" />演示消息 · 未执行真实业务任务</p>
          <RouterLink v-if="safeNotificationUrl(store.detail.actionUrl)" class="nf-button nf-primary" :to="safeNotificationUrl(store.detail.actionUrl)!" @click="store.closeDetail">{{ notificationTypes[store.detail.type].action }}<AppIcon name="arrow" :size="16" /></RouterLink>
          <button class="nf-button nf-detail-read" :disabled="store.busy" @click="store.detail.read ? store.markAsUnread(store.detail.id) : store.markAsRead(store.detail.id)"><AppIcon :name="store.detail.read ? 'bell' : 'check'" :size="16" />{{ store.detail.read ? '标记为未读' : '标记为已读' }}</button>
        </div>
      </section>
    </div>
  </Teleport>
</template>
