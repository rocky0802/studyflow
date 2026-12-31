<script setup lang="ts">
import { onBeforeUnmount, ref, shallowRef, watch } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import { storageKeys } from '@/shared/constants/storageKeys';
import { useUserStore } from '@/modules/auth/stores/user.store';
import { profileApi, profileDemoMode } from '../api/profile.api';
import { errorText, useProfileUi } from '../composables/useProfileUi';

const emit = defineEmits<{ dirty: [value: boolean]; busy: [value: boolean] }>();
const user = useUserStore();
const ui = useProfileUi();
const picker = ref<HTMLInputElement>();
const canvas = ref<HTMLCanvasElement>();
const image = shallowRef<HTMLImageElement>();
const zoom = ref(1), horizontal = ref(0), vertical = ref(0);
const error = ref(''), phase = ref(''), progress = ref<number>();
const size = 512;
let disposed = false, operation: AbortController | undefined;

const identity = () => ({ id: user.profile.id, token: localStorage.getItem(storageKeys.accessToken) });
type Identity = ReturnType<typeof identity>;
let owner: Identity | undefined;
const active = (value: Identity) => !disposed && user.profile.id === value.id &&
  localStorage.getItem(storageKeys.accessToken) === value.token;

watch(phase, value => emit('busy', !!value), { flush: 'sync' });
watch([canvas, image, zoom, horizontal, vertical], () => {
  const ctx = canvas.value?.getContext('2d');
  const img = image.value;
  if (!ctx || !img) return;
  const scale = size / Math.min(img.naturalWidth, img.naturalHeight) * zoom.value;
  const w = img.naturalWidth * scale, h = img.naturalHeight * scale;
  ctx.clearRect(0, 0, size, size);
  ctx.drawImage(img, (size - w) * (1 + horizontal.value / 100) / 2,
    (size - h) * (1 + vertical.value / 100) / 2, w, h);
}, { flush: 'post' });

function clear() {
  image.value = undefined;
  owner = undefined;
  error.value = '';
  emit('dirty', false);
}
async function select(event: Event) {
  const input = event.target as HTMLInputElement;
  const file = input.files?.[0];
  input.value = '';
  if (!file || phase.value) return;
  error.value = '';
  if (!['image/jpeg', 'image/png', 'image/webp'].includes(file.type)) { error.value = '请选择 JPG、PNG 或 WebP 格式的图片。'; return; }
  if (file.size === 0 || file.size > 5 * 1024 * 1024) { error.value = '请选择非空图片，大小不能超过 5MB。'; return; }
  const session = identity();
  phase.value = 'decode';
  const url = URL.createObjectURL(file);
  try {
    const img = new Image();
    img.src = url;
    await img.decode();
    if (!active(session)) return;
    owner = session;
    zoom.value = 1; horizontal.value = vertical.value = 0;
    image.value = img;
    emit('dirty', true);
  } catch {
    if (active(session)) error.value = '图片无法读取，请选择有效的图片文件。';
  } finally {
    URL.revokeObjectURL(url);
    phase.value = '';
  }
}
async function save() {
  const session = owner, output = canvas.value;
  if (!session || !output || phase.value || profileDemoMode) return;
  if (!active(session)) { clear(); error.value = '登录状态已变更，请重新选择图片。'; return; }
  phase.value = 'upload'; progress.value = undefined; error.value = '';
  const controller = operation = new AbortController();
  try {
    const blob = await new Promise<Blob>((resolve, reject) => {
      output.toBlob(value => value ? resolve(value) : reject(new Error('无法导出裁剪后的图片。')), 'image/png');
    });
    if (!active(session)) return;
    const next = await profileApi.uploadAvatar(new File([blob], 'avatar.png', { type: blob.type }),
      percent => { if (active(session)) progress.value = percent; }, controller.signal);
    if (!active(session) || next.id !== session.id) return;
    user.updateProfile({ ...user.profile, avatar: next.avatar ?? next.avatarUrl ?? undefined, avatarUrl: next.avatarUrl });
    clear(); ui.notify('头像已更新');
  } catch (e) {
    if (active(session)) error.value = errorText(e);
  } finally { phase.value = ''; operation = undefined; }
}
async function restore() {
  const session = identity();
  if (phase.value || !user.profile.avatar || profileDemoMode || !await ui.confirm({
    title: '恢复默认头像？', message: '服务器上已上传的头像将被移除，改为用户名首字头像。', confirmText: '恢复默认'
  }) || !active(session) || phase.value) return;
  phase.value = 'restore'; error.value = '';
  try {
    const next = await profileApi.deleteAvatar();
    if (!active(session) || next.id !== session.id) return;
    user.updateProfile({ ...user.profile, avatar: undefined, avatarUrl: undefined });
    ui.notify('已恢复默认头像');
  } catch (e) { if (active(session)) error.value = errorText(e); }
  finally { phase.value = ''; }
}
watch(() => user.profile.id, () => { operation?.abort(); clear(); });
defineExpose({ clear });
onBeforeUnmount(() => { disposed = true; operation?.abort(); clear(); });
</script>

<template>
  <div class="pf-avatar-editor">
    <span class="pf-avatar pf-avatar-large"><img v-if="user.profile.avatar" :src="user.profile.avatar" alt="当前头像" /><template v-else>{{ user.initials }}</template></span>
    <div class="pf-avatar-controls">
      <div class="pf-button-row">
        <button class="pf-button" type="button" :disabled="!!phase" @click="picker?.click()"><AppIcon name="upload" :size="15" />{{ phase === 'decode' ? '正在读取…' : '选择头像' }}</button>
        <button v-if="!image && !profileDemoMode" class="pf-link pf-muted-link" type="button" :disabled="!!phase || !user.profile.avatar" @click="restore">恢复默认</button>
      </div>
      <p class="pf-help">支持 JPG、PNG、WebP，文件大小不超过 5MB。</p>
      <div v-if="image" class="avatar-crop">
        <canvas ref="canvas" :width="size" :height="size" role="img" aria-label="裁剪后的头像预览" />
        <div class="avatar-crop-controls">
          <label>缩放<input v-model.number="zoom" type="range" min="1" max="4" step="0.05" :disabled="!!phase" /></label>
          <label>水平位置<input v-model.number="horizontal" type="range" min="-100" max="100" :disabled="!!phase" /></label>
          <label>垂直位置<input v-model.number="vertical" type="range" min="-100" max="100" :disabled="!!phase" /></label>
        </div>
      </div>
      <div v-if="image" class="pf-button-row">
        <button v-if="!profileDemoMode" class="pf-button pf-primary" type="button" :disabled="!!phase" @click="save">保存头像</button>
        <button class="pf-button" type="button" :disabled="!!phase" @click="clear">取消裁剪</button>
      </div>
      <p v-if="image && profileDemoMode" class="pf-help">本地预览模式，无法上传至服务器。</p>
      <p v-if="phase === 'upload'" role="status">{{ progress === 100 ? '图片已发送，等待服务器保存…' : progress == null ? '正在准备上传…' : `上传 ${progress}%` }}</p>
      <p v-if="error" class="pf-field-error" role="alert">{{ error }}</p>
    </div>
    <input ref="picker" type="file" accept="image/jpeg,image/png,image/webp" hidden aria-label="选择头像文件" @change="select" />
  </div>
</template>

<style scoped>
.avatar-crop { display: flex; flex-wrap: wrap; align-items: center; gap: 12px; margin-block: 10px; }
.avatar-crop canvas { width: min(112px, 100%); height: auto; border: 1px solid var(--line); border-radius: 12px; }
.avatar-crop-controls { display: grid; gap: 4px; min-width: 0; }
.avatar-crop-controls label { display: flex; flex-wrap: wrap; align-items: center; gap: 4px 8px; }
.avatar-crop-controls input { max-width: 100%; }
</style>
