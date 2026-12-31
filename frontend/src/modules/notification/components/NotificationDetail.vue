<script setup lang="ts">
import { RouterLink } from 'vue-router';
import AppIcon from '@/shared/components/AppIcon.vue';
import { useNotificationStore } from '../stores/notification.store';
import { notificationLevels, notificationTypes, safeNotificationUrl, deliveryLabel, notificationResultLabel } from '../utils/notification.utils';
import { formatBusinessTime } from '@/shared/utils/businessTime';
import { triggerLabels } from '../../tasks/types/tasks';
import NotificationEmpty from './NotificationEmpty.vue';

const store = useNotificationStore();
</script>
<template>
  <Teleport to="body">
    <div v-if="store.detailOpen" v-overlay="store.closeDetail" class="nf-overlay">
      <section class="nf-drawer" role="dialog" aria-modal="true" aria-labelledby="nf-detail-title" tabindex="-1" :aria-busy="store.detailLoading">
        <header class="nf-drawer-top"><span><AppIcon name="bell" :size="17" />消息详情</span><button class="icon-button" type="button" aria-label="关闭消息详情" @click="store.closeDetail"><AppIcon name="close" /></button></header>
        <div v-if="store.detailLoading" class="nf-detail-body" role="status" aria-label="正在加载消息详情"><div v-for="n in 5" :key="n" class="nf-skeleton-line"></div></div>
        <NotificationEmpty v-else-if="store.detailError" title="暂时无法打开消息" :description="store.detailError" error><button class="nf-button" @click="store.closeDetail">返回消息列表</button></NotificationEmpty>
        <div v-else-if="store.detail" class="nf-detail-body">
          <div class="nf-detail-labels"><span class="nf-type-icon" :class="`nf-type-${store.detail.type}`"><AppIcon :name="notificationTypes[store.detail.type].icon" :size="22" /></span><span>{{ notificationTypes[store.detail.type].label }}</span><span class="nf-level" :class="`nf-level-${store.detail.level}`">{{ notificationLevels[store.detail.level] }}</span></div>
          <h2 id="nf-detail-title">{{ store.detail.title }}</h2>
          <dl class="nf-detail-meta">
            <div><dt>消息来源</dt><dd>{{ notificationTypes[store.detail.type].label }}</dd></div>
            <div><dt>创建时间</dt><dd><time :datetime="store.detail.createdAt">{{ formatBusinessTime(store.detail.createdAt) }}</time>（北京时间）</dd></div>
            <div><dt>消息状态</dt><dd>{{ store.detail.read ? '已读' : '未读' }}</dd></div>
            <template v-if="store.detail.taskOrigin">
              <div><dt>来源任务</dt><dd>{{ store.detail.taskOrigin.taskName }} · {{ triggerLabels[store.detail.taskOrigin.triggerType] }}</dd></div>
              <div><dt>执行 ID</dt><dd>{{ store.detail.taskOrigin.executionId }}</dd></div>
              <div><dt>计划执行</dt><dd>{{ formatBusinessTime(store.detail.taskOrigin.scheduledAt) }}</dd></div>
              <div><dt>实际开始</dt><dd>{{ formatBusinessTime(store.detail.taskOrigin.startedAt) }}</dd></div>
              <div><dt>实际结束</dt><dd>{{ formatBusinessTime(store.detail.taskOrigin.finishedAt) }}</dd></div>
              <div><dt>通知处理</dt><dd>{{ notificationResultLabel(store.detail.taskOrigin.notificationResult) }}</dd></div>
            </template>
          </dl>
          <p class="nf-detail-content">{{ store.detail.content }}</p>
          <p v-if="store.detail.emailState" class="nf-detail-note">邮件通知：{{ deliveryLabel('email', store.detail.emailState, store.detail.taskOrigin?.emailSentAt) }}</p>
          <p v-if="store.detail.taskOrigin?.qqState" class="nf-detail-note">QQ 通知：{{ deliveryLabel('qq', store.detail.taskOrigin.qqState, store.detail.taskOrigin.qqSentAt) }}</p>
          <p v-if="store.detail.unavailable" class="nf-detail-note"><AppIcon name="info" :size="16" />关联内容已删除或不可访问。</p>
          <RouterLink v-if="safeNotificationUrl(store.detail.actionUrl)" class="nf-button nf-primary" :to="safeNotificationUrl(store.detail.actionUrl)!" @click="store.closeDetail">{{ notificationTypes[store.detail.type].action }}<AppIcon name="arrow" :size="16" /></RouterLink>
          <button class="nf-button nf-detail-read" :disabled="store.busy" @click="store.detail.read ? store.markAsUnread(store.detail.id) : store.markAsRead(store.detail.id)"><AppIcon :name="store.detail.read ? 'bell' : 'check'" :size="16" />{{ store.detail.read ? '标记为未读' : '标记为已读' }}</button>
        </div>
      </section>
    </div>
  </Teleport>
</template>
<style scoped>
.nf-detail-meta dd { overflow-wrap: anywhere; }
</style>
