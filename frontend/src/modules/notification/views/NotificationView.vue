<script setup lang="ts">
import { timeZoneLabel } from '@/shared/utils/businessTime';
import { computed, onMounted, onUnmounted, ref, watch } from 'vue';
import { RouterLink } from 'vue-router';
import AppIcon from '@/shared/components/AppIcon.vue';
import NotificationItem from '../components/NotificationItem.vue';
import NotificationEmpty from '../components/NotificationEmpty.vue';
import { useNotificationStore } from '../stores/notification.store';
import { dateGroup, notificationLevels, notificationTypes } from '../utils/notification.utils';
import type { NotificationLevel } from '../types/notification.types';
import type { Notification, NotificationFilters, NotificationType } from '../types/notification.types';

const store = useNotificationStore();
const keyword = ref(store.filters.keyword);
const deleteIds = ref<string[]>([]);
const confirmOpen = ref(false);
function closeConfirmation() { if (!store.busy) confirmOpen.value = false; }
let searchTimer: ReturnType<typeof setTimeout> | undefined;
const tabs: Array<{ value: NotificationFilters['read']; label: string }> = [{ value: 'all', label: '全部消息' }, { value: 'unread', label: '未读消息' }, { value: 'read', label: '已读消息' }];
const groups = computed(() => {
  const result: Array<{ title: string; items: Notification[] }> = [];
  for (const item of store.notifications) {
    const title = dateGroup(item.createdAt);
    const group = result.find(group => group.title === title);
    if (group) group.items.push(item); else result.push({ title, items: [item] });
  }
  return result;
});
const hasFilters = computed(() => Boolean(store.filters.keyword || store.filters.type || store.filters.level || store.filters.read !== 'all'));
const allSelected = computed(() => store.notifications.length > 0 && store.notifications.every(item => store.selectedIds.includes(item.id)));
const someSelected = computed(() => store.selectedIds.length > 0 && !allSelected.value);
const emptyTitle = computed(() => store.filters.keyword || store.filters.type ? '没有找到匹配的消息' : store.filters.read === 'unread' ? '未读消息，全部搞定' : store.filters.read === 'read' ? '还没有已读消息' : '消息箱很清爽');
const emptyDescription = computed(() => store.filters.keyword || store.filters.type ? '试试其他关键词，或清除筛选条件。' : store.filters.read === 'unread' ? '专注当下吧，新的学习动态我们会替你收好。' : '新的学习提醒、任务结果和系统动态会出现在这里。');

watch(keyword, value => {
  clearTimeout(searchTimer);
  searchTimer = setTimeout(() => { if (value.trim() !== store.filters.keyword) void store.setFilters({ keyword: value.trim() }); }, 300);
});
function closeMenus(event: PointerEvent) {
  document.querySelectorAll<HTMLDetailsElement>('.nf-menu[open]').forEach(menu => {
    if (!menu.contains(event.target as Node)) menu.open = false;
  });
}
onMounted(() => document.addEventListener('pointerdown', closeMenus));
onUnmounted(() => { clearTimeout(searchTimer); store.exitSelection(); document.removeEventListener('pointerdown', closeMenus); });
function clearFilters() { clearTimeout(searchTimer); keyword.value = ''; void store.clearFilters(); }
function clearMessages(all:boolean) {
  if(window.confirm(`确认删除${all?'全部':'全部已读'}消息？删除后无法恢复，不影响关联资料。`)) void store.clearMessages(all);
}
function askDelete(ids: string[]) { deleteIds.value = [...ids]; confirmOpen.value = true; }
async function confirmDelete() {
  const ok = deleteIds.value.length === 1 ? await store.deleteNotification(deleteIds.value[0]!) : await store.batchDeleteNotifications(deleteIds.value);
  if (ok) confirmOpen.value = false;
}
function selectAll() { store.selectedIds = allSelected.value ? [] : store.notifications.map(item => item.id); }
</script>
<template>
  <div class="nf-page">
    <header class="nf-page-heading">
      <div><div class="nf-title-line"><h2>消息中心</h2></div><p>及时了解学习动态与系统通知。</p></div>
      <div class="nf-heading-actions"><button class="nf-button" :disabled="!store.unreadCount || store.busy || store.loading" @click="store.markAllAsRead"><AppIcon name="check" :size="16" />全部已读</button><RouterLink class="nf-button" to="/settings?section=notifications"><AppIcon name="settings" :size="16" />消息设置</RouterLink></div>
    </header>

    <section class="nf-stats" aria-label="消息统计">
      <button :class="{ active: store.filters.read === 'all' }" :aria-pressed="store.filters.read === 'all'" @click="store.setFilters({ read: 'all' })"><span class="nf-stat-copy"><span>全部消息</span><strong>{{ !store.initialized && store.loading ? '—' : store.totalCount }}</strong></span><span class="nf-stat-icon"><AppIcon name="bell" :size="21" /></span></button>
      <button :class="{ active: store.filters.read === 'unread' }" :aria-pressed="store.filters.read === 'unread'" @click="store.setFilters({ read: 'unread' })"><span class="nf-stat-copy"><span>未读消息<span class="nf-tiny-dot"></span></span><strong>{{ !store.initialized && store.loading ? '—' : store.unreadCount }}</strong></span><span class="nf-stat-icon nf-stat-unread"><AppIcon name="message" :size="21" /></span></button>
      <button :class="{ active: store.filters.read === 'read' }" :aria-pressed="store.filters.read === 'read'" @click="store.setFilters({ read: 'read' })"><span class="nf-stat-copy"><span>已读消息</span><strong>{{ !store.initialized && store.loading ? '—' : store.readCount }}</strong></span><span class="nf-stat-icon"><AppIcon name="check" :size="21" /></span></button>
    </section>

    <section class="nf-inbox" aria-label="消息收件箱">
      <div class="nf-inbox-top"><div class="nf-tabs" role="tablist" aria-label="消息状态"><button v-for="(tab, index) in tabs" :id="`nf-tab-${tab.value}`" :key="tab.value" role="tab" :tabindex="store.filters.read === tab.value ? 0 : -1" :aria-selected="store.filters.read === tab.value" aria-controls="nf-results" :class="{ active: store.filters.read === tab.value }" @click="store.setFilters({ read: tab.value })" @keydown.right.prevent="store.setFilters({ read: tabs[(index + 1) % tabs.length]!.value }); ($event.currentTarget as HTMLElement).parentElement?.querySelectorAll<HTMLButtonElement>('[role=tab]')[(index + 1) % tabs.length]?.focus()" @keydown.left.prevent="store.setFilters({ read: tabs[(index + tabs.length - 1) % tabs.length]!.value }); ($event.currentTarget as HTMLElement).parentElement?.querySelectorAll<HTMLButtonElement>('[role=tab]')[(index + tabs.length - 1) % tabs.length]?.focus()">{{ tab.label }}<span v-if="tab.value === 'unread' && store.unreadCount" class="nf-count">{{ store.unreadCount }}</span></button></div><button class="icon-button nf-refresh" type="button" aria-label="刷新消息" title="刷新消息" :disabled="store.loading || store.busy" @click="store.refreshNotifications"><AppIcon name="refresh" :size="16" :class="{ 'nf-spinning': store.loading }" /></button></div>
      <div class="nf-filters"><label class="nf-search"><AppIcon name="search" :size="17" /><input v-model="keyword" type="search" placeholder="搜索消息标题或内容…" aria-label="搜索消息标题或内容" /></label><div class="nf-filter-actions"><label class="nf-type-select"><AppIcon name="layers" :size="15" /><select :value="store.filters.type" aria-label="消息类型" @change="store.setFilters({ type: ($event.target as HTMLSelectElement).value as NotificationType | '' })"><option value="">全部类型</option><option v-for="(type, key) in notificationTypes" :key="key" :value="key">{{ type.label }}</option></select></label><button v-if="hasFilters" class="nf-text-button" @click="clearFilters">清除筛选</button><span class="nf-filter-divider"></span><button class="nf-text-button nf-select-mode" :disabled="store.loading || store.busy || (!store.notifications.length && !store.selectionMode)" @click="store.selectionMode ? store.exitSelection() : store.selectionMode = true"><AppIcon :name="store.selectionMode ? 'close' : 'check'" :size="16" />{{ store.selectionMode ? '退出选择' : '批量管理' }}</button></div></div>

      <div class="nf-tools">
        <label class="nf-type-select"><select aria-label="消息级别" :value="store.filters.level" @change="store.setFilters({level:($event.target as HTMLSelectElement).value as NotificationLevel|''})"><option value="">全部级别</option><option v-for="(label,key) in notificationLevels" :key="key" :value="key">{{label}}</option></select></label>
        <button class="nf-text-button" :disabled="store.busy||!store.readCount" @click="clearMessages(false)">删除已读</button>
        <button class="nf-text-button nf-danger-text" :disabled="store.busy||!store.totalCount" @click="clearMessages(true)">删除全部</button>
      </div>
      <div v-if="store.selectionMode" class="nf-batch-bar">
        <label><input class="nf-checkbox" type="checkbox" :checked="allSelected" :indeterminate="someSelected" :disabled="store.busy || store.loading" @change="selectAll" />本页全选<span class="nf-selected-copy"> · 已选 {{ store.selectedIds.length }} 项</span></label>
        <div><button class="nf-text-button" :disabled="!store.selectedIds.length || store.busy || store.loading" @click="store.batchMarkAsRead">标为已读</button>
        <button class="nf-text-button" :disabled="!store.selectedIds.length || store.busy || store.loading" @click="store.batchMarkAsUnread">标为未读</button>
        <button class="nf-text-button nf-danger-text" :disabled="!store.selectedIds.length || store.busy || store.loading" @click="askDelete(store.selectedIds)">删除</button></div>
      </div>

      <div id="nf-results" role="tabpanel" :aria-labelledby="`nf-tab-${store.filters.read}`" :aria-busy="store.loading || store.busy" class="nf-results">
        <div v-if="store.loading" class="nf-skeletons" role="status" aria-label="正在加载消息"><div v-for="n in 6" :key="n" class="nf-skeleton-row"><span class="nf-skeleton-icon"></span><div><span class="nf-skeleton-line"></span><span class="nf-skeleton-line"></span><span class="nf-skeleton-line"></span></div></div></div>
        <NotificationEmpty v-else-if="store.error" title="消息暂时没能送达" :description="store.error" error><button class="nf-button" @click="store.refreshNotifications"><AppIcon name="refresh" :size="16" />重新加载</button></NotificationEmpty>
        <NotificationEmpty v-else-if="!store.notifications.length" :title="emptyTitle" :description="emptyDescription"><button v-if="hasFilters" class="nf-button" @click="clearFilters">查看全部消息</button></NotificationEmpty>
        <template v-else><section v-for="group in groups" :key="group.title" class="nf-group" :aria-label="group.title"><h3 class="nf-group-heading">{{ group.title }}<span>{{ group.items.length }}</span></h3><NotificationItem v-for="item in group.items" :key="item.id" :item="item" :selected="store.selectedIds.includes(item.id)" :selection-mode="store.selectionMode" :expanded="false" @open="store.openDetail(item.id)" @select="store.toggleSelection(item.id)" @remove="askDelete([item.id])" /></section></template>
      </div>
      <footer v-if="store.pagination.total && !store.error" class="nf-pagination"><span>共 {{ store.pagination.total }} 条消息<span class="nf-pagination-range"> · 每页 {{ store.pagination.pageSize }} 条</span></span><div><button class="icon-button nf-prev" aria-label="上一页" :disabled="store.pagination.page <= 1 || store.loading || store.busy" @click="store.setPage(store.pagination.page - 1)"><AppIcon name="chevron" :size="16" /></button><span>{{ store.pagination.page }} <span class="nf-page-separator">/ {{ store.totalPages }}</span></span><button class="icon-button nf-next" aria-label="下一页" :disabled="store.pagination.page >= store.totalPages || store.loading || store.busy" @click="store.setPage(store.pagination.page + 1)"><AppIcon name="chevron" :size="16" /></button></div></footer>
    </section>
    <p class="nf-page-footnote"><AppIcon name="lock" :size="13" />{{timeZoneLabel(store.timezone)}} · {{ ({online:'实时连接正常',connecting:'正在连接',retrying:'连接中断，等待重试',paused:'自动重连已暂停，可手动刷新',closed:'连接已关闭'})[store.connection] }}</p>
    <Teleport to="body"><div v-if="confirmOpen" v-overlay="closeConfirmation" class="nf-overlay nf-confirm-overlay"><section class="nf-confirm" role="dialog" aria-modal="true" aria-labelledby="nf-delete-title" tabindex="-1"><span class="nf-confirm-icon"><AppIcon name="trash" :size="22" /></span><h3 id="nf-delete-title">删除{{ deleteIds.length > 1 ? `这 ${deleteIds.length} 条消息` : '这条消息' }}？</h3><p>删除后无法恢复，相关学习资料和任务不会受到影响。</p><p v-if="store.actionError" class="nf-danger-text" role="alert">{{ store.actionError }}</p><div><button class="nf-button" :disabled="store.busy" @click="closeConfirmation">取消</button><button class="nf-button nf-danger-button" :disabled="store.busy" @click="confirmDelete">{{ store.busy ? '正在删除…' : '确认删除' }}</button></div></section></div></Teleport>
  </div>
</template>
