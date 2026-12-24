<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import { useUserStore } from '@/modules/auth/stores/user.store';
import { profileApi, profileDemoMode } from '../api/profile.api';
import { errorText, useProfileUi } from '../composables/useProfileUi';
const emit = defineEmits<{ dirty: [value: boolean]; busy: [value: boolean] }>();
const user = useUserStore(); const ui = useProfileUi(); const picker = ref<HTMLInputElement>();
const preview = ref(''); const error = ref(''); const busy = ref(false);
const source = computed(() => preview.value || user.profile.avatar);
watch(busy, v => emit('busy', v));
function clear() { if (preview.value) URL.revokeObjectURL(preview.value); preview.value = ''; emit('dirty', false); }
async function upload(event: Event) {
  const input = event.target as HTMLInputElement; const file = input.files?.[0]; input.value = '';
  if (!file || busy.value) return; error.value = '';
  if (!['image/jpeg', 'image/png', 'image/webp'].includes(file.type)) { error.value = '请选择 JPG、PNG 或 WebP 格式的图片。'; return; }
  if (file.size > 5 * 1024 * 1024) { error.value = '图片大小不能超过 5MB。'; return; }
  busy.value = true;
  const localUrl = URL.createObjectURL(file);
  try {
    await new Promise<void>((resolve, reject) => { const img = new Image(); img.onload = () => resolve(); img.onerror = () => reject(new Error('图片无法读取，请选择有效的图片文件。')); img.src = localUrl; });
    if (profileDemoMode) { clear(); preview.value = localUrl; emit('dirty', true); }
    else { user.updateProfile(await profileApi.uploadAvatar(file)); URL.revokeObjectURL(localUrl); ui.notify('头像已更新'); }
  } catch (e) { URL.revokeObjectURL(localUrl); error.value = errorText(e); }
  finally { busy.value = false; }
}
async function restore() {
  if (busy.value) return;
  if (preview.value) { clear(); error.value = ''; return; }
  if (!user.profile.avatar || !await ui.confirm({ title: '恢复默认头像？', message: '服务器上已上传的头像将被移除，改为用户名首字头像。', confirmText: '恢复默认' })) return;
  if (profileDemoMode) { error.value = '恢复服务器头像需要后端接口。'; return; }
  busy.value = true; error.value = '';
  try { user.updateProfile(await profileApi.deleteAvatar()); ui.notify('已恢复默认头像'); } catch (e) { error.value = errorText(e); } finally { busy.value = false; }
}
defineExpose({ clear }); onBeforeUnmount(clear);
</script>
<template><div class="pf-avatar-editor"><span class="pf-avatar pf-avatar-large"><img v-if="source" :src="source" alt="头像预览" /><template v-else>{{ user.initials }}</template></span><div class="pf-avatar-controls"><div class="pf-button-row"><button class="pf-button" type="button" :disabled="busy" @click="picker?.click()"><AppIcon name="upload" :size="15" />{{ busy ? '处理中…' : '上传头像' }}</button><button class="pf-link pf-muted-link" type="button" :disabled="busy || !source" @click="restore">恢复默认</button></div><p class="pf-help">支持 JPG、PNG、WebP，文件大小不超过 5MB</p><p v-if="profileDemoMode" class="pf-help" :class="{ 'pf-preview-warning': preview }">{{ preview ? '仅本地临时预览，尚未保存至服务器，保存资料不会上传此头像。' : '当前模式下，上传的头像仅用于本地临时预览。' }}</p><p v-if="error" class="pf-field-error" role="alert">{{ error }}</p></div><input ref="picker" type="file" accept="image/jpeg,image/png,image/webp" hidden aria-label="选择头像文件" @change="upload" /></div></template>
