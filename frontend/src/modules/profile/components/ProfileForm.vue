<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import { useUserStore } from '@/modules/auth/stores/user.store';
import { profileDemoMode } from '../api/profile.api';
import { useProfileEditor } from '../composables/useProfile';
import { useProfileUi } from '../composables/useProfileUi';
import AvatarUploader from './AvatarUploader.vue';
const emit = defineEmits<{ dirty: [value: boolean]; busy: [value: boolean]; security: [] }>();
const user = useUserStore(); const ui = useProfileUi(); const { saving, error, save } = useProfileEditor();
const username = ref(user.profile.username); const bio = ref(user.profile.bio || '');
const avatarDirty = ref(false); const avatarBusy = ref(false); const avatar = ref<InstanceType<typeof AvatarUploader>>();
const formDirty = computed(() => username.value !== user.profile.username || bio.value !== (user.profile.bio || ''));
const dirty = computed(() => formDirty.value || avatarDirty.value);
const busy = computed(() => saving.value || avatarBusy.value);
const count = computed(() => Array.from(bio.value ?? '').length);
watch(dirty, value => emit('dirty', value), { immediate: true }); watch(busy, value => emit('busy', value));
function reset() { username.value = user.profile.username; bio.value = user.profile.bio || ''; error.value = ''; avatar.value?.clear(); }
async function cancel() {
  if (busy.value) return;
  if (dirty.value && !await ui.confirm({ title: '放弃本次修改？', message: '尚未保存的资料和头像预览会被清除。', confirmText: '放弃修改' })) return;
  reset();
}
async function submit() {
  if (busy.value || !formDirty.value || !await save(username.value, bio.value)) return;
  username.value = user.profile.username;
  bio.value = user.profile.bio || '';
  ui.notify(profileDemoMode ? '资料已保存到当前预览，尚未同步至服务器' : '个人资料已更新');
}
</script>
<template><section class="pf-card pf-form-card"><header class="pf-section-header"><div><h3>基本资料</h3><p>管理你的个人信息，让 StudyFlow 更了解你。</p></div><span class="pf-section-icon"><AppIcon name="user" :size="19" /></span></header>
  <form novalidate :aria-busy="busy" @submit.prevent="submit"><fieldset :disabled="busy" class="pf-fieldset"><div class="pf-form-row"><div class="pf-row-label">个人头像<span>为你的学习空间增添个性</span></div><AvatarUploader ref="avatar" @dirty="avatarDirty = $event" @busy="avatarBusy = $event" /></div>
  <div class="pf-form-row"><label for="pf-username" class="pf-row-label">用户名 <b>*</b><span>你在 StudyFlow 中的展示名称</span></label><div class="pf-field"><input id="pf-username" v-model="username" type="text" placeholder="设置你的用户名" maxlength="40" autocomplete="nickname" aria-describedby="pf-username-help" :aria-invalid="!!error" /><small id="pf-username-help">2～20 个字符，支持中文、英文、数字及常用字符</small></div></div>
  <div class="pf-form-row"><label for="pf-email" class="pf-row-label">邮箱地址<span>用于登录与接收账户通知</span></label><div class="pf-field"><div class="pf-input-icon"><AppIcon name="mail" :size="16" /><input id="pf-email" :value="user.profile.email" readonly type="email" /><AppIcon name="lock" :size="14" /></div><small>如需更换邮箱，请前往<button class="pf-link" type="button" @click="emit('security')">账号安全<AppIcon name="arrow" :size="12" /></button>完成身份验证</small></div></div>
  <div class="pf-form-row"><label for="pf-bio" class="pf-row-label">个人简介<span>一句话介绍自己或学习愿景</span></label><div class="pf-field"><div class="pf-textarea"><textarea id="pf-bio" v-model="bio" rows="3" maxlength="200" placeholder="保持好奇，持续学习。写下你的学习故事…" aria-describedby="pf-bio-count" /><span id="pf-bio-count">{{ count }} / 200</span></div><small>分享一点关于你的事，让每一次交流更有温度。</small></div></div>
  <div class="pf-form-row pf-id-row"><span class="pf-row-label">User ID<span>账户的系统唯一标识</span></span><div class="pf-field"><code>{{ user.profile.id || '等待服务器同步' }}</code><small>由系统分配，不可修改；登录仍使用邮箱地址。</small></div></div></fieldset>
  <p v-if="error" class="pf-form-error" role="alert"><AppIcon name="info" :size="16" />{{ error }}</p>
  <footer class="pf-form-footer"><span><AppIcon name="lock" :size="14" />你的个人信息受到安全保护</span><div class="pf-button-row"><button class="pf-button" type="button" :disabled="busy || !dirty" @click="cancel">取消修改</button><button class="pf-button pf-primary" type="submit" :disabled="busy || !formDirty"><span v-if="saving" class="pf-spinner" /><AppIcon v-else name="check" :size="16" />{{ saving ? '保存中…' : '保存修改' }}</button></div></footer></form>
</section></template>
