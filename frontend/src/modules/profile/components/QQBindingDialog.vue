<script setup lang="ts">
import { computed, ref } from 'vue';
import { formatBusinessTime } from '@/shared/utils/businessTime';
import AppIcon from '@/shared/components/AppIcon.vue';
import ProfileDialog from './ProfileDialog.vue';
import { useQQBinding } from '../composables/useAccountBinding';
import { useProfileUi } from '../composables/useProfileUi';
defineProps<{ open: boolean }>(); const emit = defineEmits<{ close: []; bound: [] }>(); const ui = useProfileUi(); const copyError = ref('');
const { code, remaining, error, busy, checking, generate, refresh, bots, selected, loadBots } = useQQBinding(() => { emit('bound'); emit('close'); ui.notify('QQ 账号已由服务器验证并绑定'); });
const available = computed(() => bots.value.filter(b => b.available));
const countdown = computed(() => `${Math.floor(remaining.value / 60).toString().padStart(2, '0')}:${(remaining.value % 60).toString().padStart(2, '0')}`);
async function copy() { copyError.value = ''; try { await navigator.clipboard.writeText(code.value?.command || ''); ui.notify('绑定指令已复制'); } catch { copyError.value = '复制失败，请手动选择并复制上方指令。'; } }
async function check() { const bound = await refresh(); if (!bound && !error.value) ui.notify('尚未检测到绑定，请用本人的 QQ 私聊本账号运行中的官方机器人，发送完整指令。'); }
</script>
<template>
  <ProfileDialog :open="open" title="连接 QQ 学习助手" @close="emit('close')">
    <p class="pf-dialog-description">绑定仅用于确认身份，主动私聊仍受 QQ 官方权限和频率限制。</p>
    <ol class="pf-binding-steps">
      <li><b>1</b><span>选择本账号在线且开启私聊的官方机器人。</span></li>
      <li><b>2</b><span>用本人的 QQ 私聊该机器人，发送下方完整指令。不要发到群里。</span></li>
      <li><b>3</b><span>验证完成后，此页面将自动更新绑定状态。</span></li>
    </ol>
    <select v-if="available.length > 1" v-model="selected" class="pf-button" aria-label="绑定机器人" :disabled="busy" @change="generate">
      <option disabled value="">请选择机器人</option><option v-for="bot in available" :key="bot.botId" :value="bot.botId">{{ bot.botName }} · {{ bot.botId.slice(0, 6) }}</option>
    </select>
    <p v-for="bot in bots.filter(b => !b.available)" :key="bot.botId" class="pf-help">{{ bot.botName }}：{{ bot.reason }}</p>
    <button v-if="!code && !busy" type="button" class="pf-button" @click="loadBots">刷新机器人状态</button>
    <div class="pf-code-panel">
      <template v-if="code"><strong>{{ code.botName }}</strong><small>{{ remaining ? '复制并发送完整指令' : '绑定码已过期，请重新生成' }}</small><code>{{ code.command }}</code><span>剩余 {{ countdown }} · 北京时间 {{ formatBusinessTime(code.expiresAt) }} 到期</span><button class="pf-button" type="button" :disabled="!remaining" @click="copy"><AppIcon name="copy" :size="15" />复制指令</button></template>
      <template v-else><AppIcon name="lock" :size="26" /><strong>等待申请绑定码</strong><small>绑定码由服务器生成，仅可使用一次。</small></template>
    </div>
    <p v-if="error || copyError" class="pf-field-error" role="alert">{{ error || copyError }}</p>
    <p class="pf-help">请勿向他人分享绑定码。直接填写 QQ 号码无法完成身份验证。</p>
    <template #footer><button class="pf-button" type="button" :disabled="busy || checking" @click="check"><AppIcon name="refresh" :size="15" />{{ checking ? '查询中…' : '刷新绑定状态' }}</button><button class="pf-button pf-primary" type="button" :disabled="busy || !selected" @click="generate">{{ busy ? '申请中…' : code ? '重新生成' : '申请绑定码' }}</button></template>
  </ProfileDialog>
</template>
