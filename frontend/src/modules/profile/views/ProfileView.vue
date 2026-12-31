<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, onErrorCaptured, provide, ref, watch } from 'vue';
import { onBeforeRouteLeave, onBeforeRouteUpdate, useRoute } from 'vue-router';
import AppIcon from '@/shared/components/AppIcon.vue';
import ProfileOverview from '../components/ProfileOverview.vue';
import ProfileStatistics from '../components/ProfileStatistics.vue';
import ProfileTabs from '../components/ProfileTabs.vue';
import ProfileForm from '../components/ProfileForm.vue';
import ProfileDialog from '../components/ProfileDialog.vue';
import ProfileNotice from '../components/ProfileNotice.vue';
import AccountSecurityView from './AccountSecurityView.vue';
import AccountBindingView from './AccountBindingView.vue';
import LearningProfileForm from '../components/LearningProfileForm.vue';
import DataManagementPanel from '../components/DataManagementPanel.vue';
import { useProfile } from '../composables/useProfile';
import { profileUiKey, type Confirmation } from '../composables/useProfileUi';
import { profileDemoMode } from '../api/profile.api';
import type { ProfileTab } from '../types/profile.types';

const { user, statistics, statisticsLoading, statisticsError, loading, error, load, loadStatistics, dispose } = useProfile();
const route = useRoute();
const exportKind = computed(() => route.query.export === 'notes' || route.query.export === 'conversations' ? route.query.export : undefined);
function parseTab(tab: unknown): ProfileTab {
  return tab === 'bindings' || tab === 'security' || tab === 'learning' || tab === 'data' ? tab : 'personal';
}
const active = ref<ProfileTab>(parseTab(route.query.tab)); const dirty = ref(false); const busy = ref(false);
const panelError = ref(''); const panelGeneration = ref(0);
const toast = ref('');
const confirmation = ref<Confirmation | null>(null); let resolveConfirmation: ((value: boolean) => void) | undefined;
let toastTimer: ReturnType<typeof setTimeout> | undefined;
function notify(message: string) { toast.value = message; clearTimeout(toastTimer); toastTimer = setTimeout(() => { toast.value = ''; }, 4500); }
function confirm(options: Confirmation): Promise<boolean> { if (resolveConfirmation) return Promise.resolve(false); confirmation.value = options; return new Promise(resolve => { resolveConfirmation = resolve; }); }
function settle(value: boolean) { confirmation.value = null; resolveConfirmation?.(value); resolveConfirmation = undefined; }
provide(profileUiKey, { notify, confirm });
onErrorCaptured((cause) => {
  panelError.value = cause instanceof Error ? cause.message : '标签内容加载失败';
  return false;
});
async function mayLeave() { if (busy.value) { notify('正在保存，请稍候再离开'); return false; } return !dirty.value || confirm({ title: '有尚未保存的修改', message: '离开后，本次修改与本地头像预览将丢失。', confirmText: '放弃并离开' }); }
async function changeTab(tab: ProfileTab) { if (tab === active.value || !await mayLeave()) return; dirty.value = false; busy.value = false; active.value = tab; }
function beforeUnload(event: BeforeUnloadEvent) { if (dirty.value || busy.value) { event.preventDefault(); event.returnValue = ''; } }
onBeforeRouteLeave(mayLeave);
onBeforeRouteUpdate((to, from) => to.query.tab === from.query.tab || mayLeave());
watch(() => route.query.tab, tab => { dirty.value = false; active.value = parseTab(tab); });
const expired = computed(() => [error.value, statisticsError.value].some(v => v.includes('登录已过期')));
watch(() => user.profile.id, (id, previous) => {
  if (id !== previous && previous) {
    dirty.value = false; busy.value = false;
    if (id) { void load(); void loadStatistics(); }
  }
});
onMounted(() => { void load(); void loadStatistics(); window.addEventListener('beforeunload', beforeUnload); window.addEventListener('focus', loadStatistics); });
onBeforeUnmount(() => { dispose(); clearTimeout(toastTimer); settle(false); window.removeEventListener('beforeunload', beforeUnload); window.removeEventListener('focus', loadStatistics); });
</script>
<template><div class="pf-page">
  <ProfileOverview />
  <ProfileStatistics :statistics="statistics" :loading="statisticsLoading" :error="!!statisticsError" />
  <div v-if="profileDemoMode" class="pf-mode-note"><AppIcon name="info" :size="15" /><span><strong>本地预览模式</strong> · 资料与学习档案仅在当前页面会话中演示，尚未保存至服务器。学习统计等待真实数据。</span></div>
  <ProfileNotice :loading="loading" :error="error" @retry="load" />
  <ProfileNotice :error="statisticsError && `学习统计加载失败：${statisticsError}`" @retry="loadStatistics" />
  <RouterLink v-if="expired" :to="{ path: '/login', query: { reauth: '1', redirect: route.fullPath } }" class="pf-link">重新登录</RouterLink>
  <ProfileTabs :model-value="active" @update:model-value="changeTab" />
  <div id="pf-tab-panel" role="tabpanel" :aria-labelledby="`pf-tab-${active}`" tabindex="0">
    <div v-if="panelError" class="pf-notice pf-error" role="alert"><AppIcon name="info" :size="17" /><span>{{ panelError }}</span><button class="pf-link" type="button" @click="panelError = ''; panelGeneration++">重试</button></div>
    <div v-if="active === 'personal'" class="pf-personal-layout">
      <ProfileForm v-if="!loading && !error" @dirty="dirty = $event" @busy="busy = $event" @security="changeTab('security')" />
      <aside class="pf-aside"><article class="pf-card pf-tip-card"><span class="pf-tip-icon"><AppIcon name="brain" :size="22" /></span><span class="pf-kicker">为你而学</span><h3>让 AI 更懂你的学习</h3><p>完善学习档案，记录你的方向与目标，开启更适合自己的学习旅程。</p><button class="pf-link" type="button" @click="changeTab('learning')">完善学习档案<AppIcon name="arrow" :size="15" /></button><div class="pf-tip-divider"></div><div class="pf-tip-feature"><AppIcon name="book" :size="16" /><span>贴合你的知识水平</span></div><div class="pf-tip-feature"><AppIcon name="zap" :size="16" /><span>围绕目标，循序渐进</span></div><div class="pf-tip-feature"><AppIcon name="lock" :size="16" /><span>由你决定是否授权 AI 使用</span></div></article><div class="pf-privacy-note"><AppIcon name="lock" :size="16" /><p>你的信息，由你掌控。<br />学习档案仅在主动授权后用于个性化辅导。</p></div></aside></div>
    <AccountSecurityView v-else-if="active === 'security'" :open-password="route.query.action === 'password'" />
    <AccountBindingView v-else-if="active === 'bindings'" />
    <LearningProfileForm v-else-if="active === 'learning'" @dirty="dirty = $event" @busy="busy = $event" />
    <DataManagementPanel v-else-if="active === 'data'" :key="`data-${user.profile.id}-${panelGeneration}-${route.fullPath}`" :initial-export="exportKind" :focus-cleanup="route.query.action === 'cleanup'" @changed="loadStatistics" />
  </div>
  <div class="pf-page-footer"><span class="pf-footer-brand">StudyFlow</span><span>让学习有迹可循，让成长自然发生。</span><AppIcon name="lock" :size="13" /></div>
  <ProfileDialog :open="!!confirmation" :title="confirmation?.title || '确认操作'" @close="settle(false)"><p class="pf-dialog-description">{{ confirmation?.message }}</p><template #footer><button class="pf-button" type="button" autofocus @click="settle(false)">继续编辑 / 取消</button><button class="pf-button" :class="confirmation?.danger ? 'pf-danger-solid' : 'pf-primary'" type="button" @click="settle(true)">{{ confirmation?.confirmText || '确认' }}</button></template></ProfileDialog>
  <Teleport to="body"><Transition name="pf-toast"><div v-if="toast" class="pf-toast-message" role="status"><AppIcon name="check" :size="17" />{{ toast }}</div></Transition></Teleport>
</div></template>
<style src="../styles/profile.css"></style>
