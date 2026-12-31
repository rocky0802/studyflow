<script setup lang="ts">
import { onMounted, onUnmounted, reactive, ref } from 'vue';
import { permission } from '@/modules/notification/services/notification-stream';
import { inspectMedia, testMedia, type MediaKind, type MediaPermission } from '../utils/browserPermissions';
import SettingsItem from './SettingsItem.vue';
import SettingsSection from './SettingsSection.vue';

const kinds = [{ id: 'microphone', name: '麦克风' }, { id: 'camera', name: '摄像头' }] as const;
const media = reactive<Record<MediaKind, MediaPermission | 'checking'>>({ microphone: 'checking', camera: 'checking' });
const notifications = ref<ReturnType<typeof permission>>(permission());
const busy = ref<MediaKind | 'notifications'>();
const messages = reactive({ microphone: '', camera: '', notifications: '' });
const help = ref(false);
const labels = {
  checking: '读取中', granted: '已授权', denied: '已拒绝', prompt: '尚未授权', default: '尚未授权',
  insecure: '非安全环境', unsupported: '浏览器不支持', unqueryable: '浏览器不支持查询', failed: '权限检测失败'
};
let revision = 0;
async function refresh() {
  if (busy.value) return;
  const current = ++revision;
  notifications.value = permission();
  await Promise.all(kinds.map(async ({ id }) => {
    const result = await inspectMedia(id);
    if (current === revision) media[id] = result;
  }));
}
async function requestMedia(id: MediaKind) {
  if (busy.value) return;
  revision++;
  busy.value = id;
  messages[id] = '';
  try {
    const result = await testMedia(id);
    media[id] = result.state;
    messages[id] = result.message;
  } finally { busy.value = undefined; }
}
async function requestNotification() {
  if (busy.value || permission() !== 'default') return;
  busy.value = 'notifications';
  messages.notifications = '';
  try {
    notifications.value = await Notification.requestPermission();
    if (notifications.value === 'denied') help.value = true;
  } catch { messages.notifications = '通知授权请求失败，请检查浏览器或系统的站点权限。'; }
  finally { busy.value = undefined; }
}
function sendTest() {
  if (permission() !== 'granted') { void refresh(); return; }
  try {
    new Notification('StudyFlow 测试通知', { body: '这是一条由你主动发送的浏览器通知测试。', tag: 'studyflow-permission-test' });
    messages.notifications = '已向浏览器提交测试通知。';
  } catch { messages.notifications = '浏览器无法在此页面显示通知，请检查系统通知设置或使用支持的桌面浏览器。'; }
}
onMounted(() => { void refresh(); window.addEventListener('focus', refresh); });
onUnmounted(() => { revision++; window.removeEventListener('focus', refresh); });
</script>

<template>
  <SettingsSection title="浏览器权限" description="仅在你点击后请求权限。麦克风和摄像头的测试流会立即释放。">
    <SettingsItem v-for="{ id, name } in kinds" :key="id" :title="name" :description="messages[id] || undefined">
      <div class="permission-actions">
        <span class="permission-pill" :class="media[id] === 'granted' ? 'success' : media[id] === 'denied' ? 'danger' : 'neutral'">{{ labels[media[id]] }}</span>
        <button v-if="!['insecure', 'unsupported', 'denied'].includes(media[id])" class="subtle-action" type="button" :disabled="!!busy" @click="requestMedia(id)">{{ busy === id ? '请求中…' : media[id] === 'granted' ? `测试${name}` : `授权${name}` }}</button>
      </div>
    </SettingsItem>
    <SettingsItem title="浏览器通知" :description="messages.notifications || '站点授权只对当前浏览器生效；业务通知还需在通知设置中开启。'">
      <div class="permission-actions">
        <span class="permission-pill" :class="notifications === 'granted' ? 'success' : notifications === 'denied' ? 'danger' : 'neutral'">{{ labels[notifications] }}</span>
        <button v-if="notifications === 'default'" class="subtle-action" type="button" :disabled="!!busy" @click="requestNotification">{{ busy === 'notifications' ? '请求中…' : '开启通知' }}</button>
        <button v-else-if="notifications === 'granted'" class="subtle-action" type="button" @click="sendTest">发送测试通知</button>
      </div>
    </SettingsItem>
    <SettingsItem title="权限管理">
      <div class="permission-actions">
        <button class="subtle-action" type="button" :aria-expanded="help" @click="help = !help">授权指引</button>
        <button class="subtle-action" type="button" :disabled="!!busy" @click="refresh">刷新状态</button>
      </div>
    </SettingsItem>
    <div v-if="help" class="privacy-note"><p>在地址栏旁的站点设置中允许相应权限，或在手机系统设置中检查浏览器权限，然后返回刷新状态。请使用 HTTPS 或本机 localhost；局域网 HTTP 通常不是安全环境。若浏览器仅不支持查询权限，仍可点击授权测试。</p></div>
  </SettingsSection>
</template>

<style scoped>
.permission-actions { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
</style>
