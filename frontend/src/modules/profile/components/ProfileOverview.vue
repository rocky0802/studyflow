<script setup lang="ts">
import { useUserStore } from '@/modules/auth/stores/user.store';
import AppIcon from '@/shared/components/AppIcon.vue';
import { formatDate, useProfileUi } from '../composables/useProfileUi';
const user = useUserStore();
const ui = useProfileUi();
defineEmits<{ edit: [] }>();
async function copyId() {
  try { await navigator.clipboard.writeText(user.profile.id); ui.notify('用户 ID 已复制'); }
  catch { ui.notify('无法访问剪贴板，请手动复制'); }
}
</script>
<template>
  <section class="pf-overview pf-card" aria-label="个人信息概览">
    <div class="pf-identity"><span class="pf-avatar pf-avatar-large"><img v-if="user.profile.avatar" :src="user.profile.avatar" alt="个人头像" /><template v-else>{{ user.initials }}</template></span>
      <div class="pf-identity-copy"><div class="pf-name-row"><h2>{{ user.displayName }}</h2><span class="pf-badge pf-badge-brand">个人账户</span></div><div class="pf-email-row"><AppIcon name="mail" :size="15" /><span>{{ user.profile.email || '暂无邮箱信息' }}</span><span class="pf-badge" :class="{ 'pf-badge-success': user.profile.emailVerified }"><AppIcon v-if="user.profile.emailVerified" name="check" :size="12" />{{ user.profile.emailVerified === true ? '已验证' : user.profile.emailVerified === false ? '未验证' : '验证状态待同步' }}</span></div><p class="pf-joined"><AppIcon name="clock" :size="13" />加入于 {{ formatDate(user.profile.createdAt) }}</p><div v-if="user.profile.id" class="pf-overview-id"><span>ID：{{ user.profile.id }}</span><button class="pf-copy-button" type="button" aria-label="复制用户 ID" title="复制用户 ID" @click="copyId"><AppIcon name="copy" :size="14" /></button></div></div>
      
    </div><button class="pf-button" type="button" @click="$emit('edit')"><AppIcon name="pencil" :size="15" />编辑资料</button>
  </section>
</template>
