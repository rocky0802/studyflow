<script setup lang="ts">
import { ref, watch } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import { useNotificationStore } from '../stores/notification.store';
import { formatNotificationTime, notificationLevels, notificationTypes } from '../utils/notification.utils';
import { formatBusinessTime } from '@/shared/utils/businessTime';
import type { Notification } from '../types/notification.types';

const props = defineProps<{ item: Notification; selected: boolean; selectionMode: boolean; expanded: boolean }>();
const emit = defineEmits<{ open: []; select: []; remove: [] }>();
const store = useNotificationStore();
const menu = ref<HTMLDetailsElement | null>(null);
const menuButton = ref<HTMLElement | null>(null);
watch(() => props.selectionMode, () => { if (menu.value) menu.value.open = false; });
function closeMenu(restore = false) { if (menu.value) menu.value.open = false; if (restore) menuButton.value?.focus(); }
function focusMenu(event: KeyboardEvent) {
  if (!['ArrowDown', 'ArrowUp', 'Home', 'End'].includes(event.key)) return;
  event.preventDefault();
  if (menu.value) menu.value.open = true;
  const buttons = Array.from(menu.value?.querySelectorAll<HTMLButtonElement>('button:not(:disabled)') || []);
  const current = buttons.indexOf(document.activeElement as HTMLButtonElement);
  const index = event.key === 'Home' ? 0 : event.key === 'End' ? buttons.length - 1 : (current + (event.key === 'ArrowUp' ? -1 : 1) + buttons.length) % buttons.length;
  buttons[index]?.focus();
}
</script>
<template>
  <article class="nf-item" :class="{ 'is-unread': !item.read, 'is-selected': selected, 'is-expanded': expanded }">
    <div class="nf-row">
      <input v-if="selectionMode" class="nf-checkbox" type="checkbox" :checked="selected" :aria-label="`选择 ${item.title}`" :disabled="store.busy || store.loading" @change="emit('select')" />
      <span class="nf-type-icon" :class="`nf-type-${item.type}`"><AppIcon :name="notificationTypes[item.type].icon" :size="20" /></span>
      <button class="nf-item-main" type="button" :disabled="store.busy || store.loading" :aria-expanded="expanded" @click="selectionMode ? emit('select') : emit('open')">
        <span class="nf-item-heading"><span class="nf-item-title">{{ item.title }}</span><span v-if="item.level === 'error' || item.level === 'warning'" class="nf-level" :class="`nf-level-${item.level}`"><AppIcon name="info" :size="12" />{{ notificationLevels[item.level] }}</span></span>
        <span class="nf-summary">{{ item.summary || item.content }}</span>
        <span class="nf-meta"><span>{{ item.source || notificationTypes[item.type].label }}</span><span class="nf-meta-dot">·</span><time :datetime="item.createdAt" :title="formatBusinessTime(item.createdAt)">{{ formatNotificationTime(item.createdAt) }}</time><span class="nf-mobile-type">{{ notificationTypes[item.type].label }}</span></span>
      </button>
      <span class="nf-unread-slot"><span v-if="!item.read" class="nf-unread-dot" aria-label="未读"></span></span>
      <details v-if="!selectionMode" ref="menu" class="nf-menu" @focusout="(event: FocusEvent) => { if (!menu?.contains(event.relatedTarget as Node)) closeMenu(); }" @keydown.esc.stop.prevent="closeMenu(true)" @keydown="focusMenu">
        <summary ref="menuButton" class="icon-button" :aria-label="`${item.title}的更多操作`" @click="store.busy && $event.preventDefault()"><AppIcon name="ellipsis" :size="18" /></summary>
        <div class="nf-menu-panel" role="group" aria-label="消息操作">
          <button type="button" :disabled="store.busy || store.loading" @click="closeMenu(); emit('open')"><AppIcon name="eye" :size="16" />查看详情</button>
          <button type="button" :disabled="store.busy" @click="closeMenu(); item.read ? store.markAsUnread(item.id) : store.markAsRead(item.id)"><AppIcon :name="item.read ? 'bell' : 'check'" :size="16" />{{ item.read ? '标记为未读' : '标记为已读' }}</button>
          <button class="nf-danger-text" type="button" :disabled="store.busy" @click="closeMenu(); emit('remove')"><AppIcon name="trash" :size="16" />删除消息</button>
        </div>
      </details>
    </div>
    <div v-if="expanded && !selectionMode" class="nf-inline-detail"><p>{{ item.content }}</p><slot /></div>
  </article>
</template>
