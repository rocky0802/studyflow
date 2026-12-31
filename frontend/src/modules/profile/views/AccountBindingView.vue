<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import { useAccountBinding } from '../composables/useAccountBinding';
import { formatDate } from '../composables/useProfileUi';
import { profileDemoMode } from '../api/profile.api';
import ProfileNotice from '../components/ProfileNotice.vue';
import QQBindingDialog from '../components/QQBindingDialog.vue';
const { bindings, loading, error, load, unbind } = useAccountBinding(); const open = ref(false);
const qq = computed(() => bindings.value.find(v => v.platform === 'qq'));
const wechat = computed(() => bindings.value.find(v => v.platform === 'wechat'));
import { useRoute } from 'vue-router';
const route = useRoute();
onMounted(async () => {
  await load();
  if (!error.value && route.query.bind === 'qq' && qq.value?.status !== 'bound' && !profileDemoMode) open.value = true;
});
</script>
<template><div class="pf-stack"><section class="pf-card"><header class="pf-section-header"><div><h3>连接你的学习生活</h3><p>关联第三方身份，让学习在不同设备与场景间自然延续。</p></div><AppIcon name="globe" :size="20" /></header><ProfileNotice :loading="loading" :error="error" @retry="load" /><div class="pf-binding-card"><span class="pf-service-logo qq"><svg viewBox="0 0 32 32" width="30" height="30" fill="currentColor" aria-hidden="true"><path d="M16 3c-5 0-8 4-8 10-2 3-4 7-3 8 1 1 3-1 3-1 0 3 2 5 4 6-4 0-5 2-3 3 2 1 5 0 7-1 2 1 5 2 7 1 2-1 1-3-3-3 2-1 4-3 4-6 0 0 2 2 3 1s-1-5-3-8c0-6-3-10-8-10Z" /></svg></span><div class="pf-binding-copy"><h4>QQ 学习助手 <span class="pf-badge" :class="{ 'pf-badge-success': qq?.status === 'bound' }">{{ qq?.status === 'bound' ? '已绑定' : profileDemoMode ? '待接入' : qq?.status === 'pending' ? '待验证' : '未绑定' }}</span></h4><p v-if="qq?.status === 'bound'">{{ qq.maskedIdentifier }} · 绑定于 {{ formatDate(qq.boundAt) }}</p><p v-else>绑定 QQ 后，即可通过 StudyFlow QQ 学习助手查询个人知识库、使用 AI 问答和接收受支持的学习提醒。</p><span class="pf-help">一次性绑定码验证 · 由后端安全关联账户</span></div><button class="pf-button" :class="qq?.status === 'bound' ? 'pf-danger' : 'pf-primary'" type="button" :disabled="loading || !!error" @click="qq?.status === 'bound' ? unbind() : open = true">{{ qq?.status === 'bound' ? '解除绑定' : '绑定 QQ' }}</button></div><div class="pf-binding-card"><span class="pf-service-logo wechat"><svg viewBox="0 0 32 32" width="31" height="31" fill="currentColor" aria-hidden="true"><path d="M13 4C6.9 4 2 8 2 13c0 2.8 1.6 5.2 4 6.9L5 24l4.6-2.2 2 .2c-1-1.5-1.6-3.2-1.6-5 0-5.5 5.2-10 11.5-10h.6A12.6 12.6 0 0 0 13 4Zm-4 7a1.3 1.3 0 1 1 0 2.6A1.3 1.3 0 0 1 9 11Zm7 0a1.3 1.3 0 1 1 0 2.6A1.3 1.3 0 0 1 16 11Z" /><path d="M21.5 9C16.3 9 12 12.6 12 17s4.3 8 9.5 8c1 0 2-.2 3-.4L29 27l-1.1-4a7.5 7.5 0 0 0 3.1-6c0-4.4-4.3-8-9.5-8ZM18 15a1 1 0 1 1 0 2 1 1 0 0 1 0-2Zm7 0a1 1 0 1 1 0 2 1 1 0 0 1 0-2Z" /></svg></span><div class="pf-binding-copy"><h4>微信小程序 <span class="pf-badge">{{ wechat?.status === 'bound' ? '已绑定' : '暂未开放' }}</span></h4><p>{{ wechat?.status === 'bound' ? wechat.maskedIdentifier : '未来通过微信授权关联账户，随时随地查看学习资料，让碎片时间也有收获。' }}</p><span class="pf-help">账户互通功能正在规划中</span></div><button class="pf-button" type="button" disabled title="微信授权及身份验证服务暂未接入">暂未开放</button></div></section><div class="pf-notice"><AppIcon name="lock" :size="17" /><span>第三方身份仅用于安全关联账户。机器人连接、模型和消息处理请前往 <RouterLink to="/bot" class="pf-link">QQ Bot</RouterLink> 管理。</span></div><QQBindingDialog v-if="open" :open="open" @close="open = false" @bound="load" /></div></template>
