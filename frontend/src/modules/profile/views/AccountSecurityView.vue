<script setup lang="ts">
import { onMounted, ref, watch } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import { useUserStore } from '@/modules/auth/stores/user.store';
import { useAccountSecurity } from '../composables/useAccountSecurity';
import { formatBusinessTime as formatDate } from '@/shared/utils/businessTime';
import ProfileNotice from '../components/ProfileNotice.vue';
import ChangePasswordDialog from '../components/ChangePasswordDialog.vue';
import ChangeEmailDialog from '../components/ChangeEmailDialog.vue';
const props = defineProps<{ openPassword?: boolean }>();
const user = useUserStore(); const passwordOpen = ref(false);
const emailMode = ref<'verify' | 'change' | null>(null);
watch(() => props.openPassword, value => { if (value) passwordOpen.value = true; }, { immediate: true });
const { sessions, history, loading, historyLoading, error, historyError, page, total, revoking, load, loadHistory, revoke, revokeOthers } = useAccountSecurity();
onMounted(load);
</script>
<template><div class="pf-stack">
  <section class="pf-card">
    <header class="pf-section-header"><div><h3>登录与验证</h3><p>管理登录凭据，为你的学习成果多一份保障。</p></div><AppIcon name="lock" :size="20" /></header>
    <div class="pf-setting-row">
      <span class="pf-setting-icon"><AppIcon name="mail" /></span>
      <div class="pf-setting-copy"><h4>登录邮箱 <span class="pf-badge" :class="{ 'pf-badge-success': user.profile.emailVerified }">{{ user.profile.emailVerified === true ? '已验证' : user.profile.emailVerified === false ? '未验证' : '状态待同步' }}</span></h4><p>{{ user.profile.email || '等待同步邮箱地址' }}</p></div>
      <button v-if="user.profile.emailVerified === false" class="pf-button pf-primary" type="button" @click="emailMode = 'verify'">验证邮箱</button>
      <button class="pf-button" type="button" @click="emailMode = 'change'">更换邮箱</button>
    </div>
    <div class="pf-setting-row"><span class="pf-setting-icon"><AppIcon name="lock-keyhole" /></span><div class="pf-setting-copy"><h4>登录密码</h4><p>使用至少 8 个字符的密码，修改后所有设备均需重新登录。</p></div><button class="pf-button" type="button" @click="passwordOpen = true">修改密码</button></div>
  </section>
  <section class="pf-card">
    <header class="pf-section-header"><div><h3>登录设备</h3><p>仅显示有有效会话的设备，时间为北京时间。无法确认归属的历史会话不会强行合并；退出其他所有设备也会撤销未列出的历史会话。</p></div>
      <button class="pf-button pf-danger" type="button" :disabled="loading || !!error || !!revoking || !sessions.some(s => s.current)" @click="revokeOthers">退出其他所有设备</button>
      <button class="pf-button" type="button" :disabled="loading || !!revoking" @click="load"><AppIcon name="refresh" :size="15" />刷新</button>
    </header>
    <ProfileNotice :loading="loading" :error="error" @retry="load" />
    <div v-if="!loading && !error && !sessions.length" class="pf-empty"><strong>暂无有效设备</strong></div>
    <div v-for="session in sessions" :key="session.id" class="pf-setting-row"><span class="pf-setting-icon"><AppIcon name="globe" /></span>
      <div class="pf-setting-copy"><h4>{{ session.deviceName }} <span v-if="session.current" class="pf-badge pf-badge-success">当前设备</span></h4>
        <p>{{ [session.deviceType, session.browser, session.operatingSystem].filter(Boolean).join(' · ') }}</p>
        <p>最近登录 {{ formatDate(session.createdAt) }} · 最近活动 {{ formatDate(session.lastActiveAt) }}</p>
      </div>
      <button v-if="!session.current" class="pf-button pf-danger" type="button" :disabled="!!revoking" @click="revoke(session)">{{ revoking === session.id ? '退出中…' : '退出设备' }}</button>
    </div>
  </section>
  <section class="pf-card"><header class="pf-section-header"><div><h3>最近登录记录</h3><p>留意账户活动，登录 IP 以脱敏形式展示。</p></div></header><ProfileNotice :loading="historyLoading" :error="historyError" @retry="loadHistory()" /><div v-if="!historyLoading && !historyError && !history.length" class="pf-empty"><AppIcon name="clock" :size="28" /><strong>暂无登录记录</strong></div><div v-for="item in history" :key="item.id" class="pf-setting-row"><span class="pf-setting-icon"><AppIcon name="clock" /></span><div class="pf-setting-copy"><h4>{{ item.deviceName }}</h4><p>{{ formatDate(item.loginAt) }} · IP {{ item.maskedIp }}</p></div><span class="pf-badge" :class="item.success ? 'pf-badge-success' : 'pf-danger'">{{ item.success ? '登录成功' : '登录失败' }}</span></div><footer v-if="total > 5" class="pf-pagination"><button class="pf-button" type="button" :disabled="page <= 1 || historyLoading" @click="loadHistory(page - 1)">上一页</button><span>第 {{ page }} / {{ Math.ceil(total / 5) }} 页</span><button class="pf-button" type="button" :disabled="page * 5 >= total || historyLoading" @click="loadHistory(page + 1)">下一页</button></footer></section>
  <section class="pf-card"><header class="pf-section-header"><div><h3>高级安全</h3><p>更多账户保护能力，逐步开放。</p></div></header><div v-for="item in [{ icon: 'lock' as const, title: '双因素认证', description: '在密码之外，增加一层身份验证。' }, { icon: 'bell' as const, title: '异常登录提醒', description: '检测到异常活动时，及时通知你。' }]" :key="item.title" class="pf-setting-row"><span class="pf-setting-icon"><AppIcon :name="item.icon" /></span><div class="pf-setting-copy"><h4>{{ item.title }}</h4><p>{{ item.description }}</p></div><span class="pf-badge">暂未开放</span></div></section>
  <ChangePasswordDialog v-if="passwordOpen" :open="passwordOpen" @close="passwordOpen = false" />
  <ChangeEmailDialog v-if="emailMode" open :verify-only="emailMode === 'verify'" @close="emailMode = null" />
</div></template>
