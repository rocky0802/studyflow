<script setup lang="ts">
import { computed, ref } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import ProfileDialog from './ProfileDialog.vue';
import { useQQBinding } from '../composables/useAccountBinding';
import { useProfileUi } from '../composables/useProfileUi';
defineProps<{ open: boolean }>(); const emit = defineEmits<{ close: []; bound: [] }>(); const ui = useProfileUi(); const copyError = ref('');
const { code, remaining, error, busy, checking, generate, refresh } = useQQBinding(() => { emit('bound'); emit('close'); ui.notify('QQ 账号已由服务器验证并绑定'); });
const countdown = computed(() => `${Math.floor(remaining.value / 60).toString().padStart(2, '0')}:${(remaining.value % 60).toString().padStart(2, '0')}`);
async function copy() { copyError.value = ''; try { await navigator.clipboard.writeText(code.value?.command || ''); ui.notify('绑定指令已复制'); } catch { copyError.value = '复制失败，请手动选择并复制上方指令。'; } }
async function check() { const bound = await refresh(); if (!bound && !error.value) ui.notify('尚未检测到绑定，请先向 QQ 学习助手发送指令'); }
</script>
<template><ProfileDialog :open="open" title="连接 QQ 学习助手" @close="emit('close')"><p class="pf-dialog-description">使用一次性绑定码，安全关联你的 StudyFlow 账户。</p><ol class="pf-binding-steps"><li><b>1</b><span>申请下方专属的一次性绑定码。</span></li><li><b>2</b><span>在 QQ 中向 StudyFlow 学习机器人发送绑定指令。</span></li><li><b>3</b><span>机器人验证身份后，此页面将自动更新绑定状态。</span></li></ol><div class="pf-code-panel"><template v-if="code"><small>{{ remaining ? '复制并发送完整指令' : '绑定码已过期，请重新生成' }}</small><code>{{ code.command }}</code><span>有效期 {{ countdown }}</span><button class="pf-button" type="button" :disabled="!remaining" @click="copy"><AppIcon name="copy" :size="15" />复制指令</button></template><template v-else><AppIcon name="lock" :size="26" /><strong>等待申请绑定码</strong><small>绑定码由服务器生成，仅可使用一次。</small></template></div><p v-if="error || copyError" class="pf-field-error" role="alert">{{ error || copyError }}</p><p class="pf-help">请勿向他人分享绑定码。直接填写 QQ 号码无法完成身份验证。</p><template #footer><button class="pf-button" type="button" :disabled="busy || checking" @click="check"><AppIcon name="refresh" :size="15" />{{ checking ? '查询中…' : '刷新绑定状态' }}</button><button class="pf-button pf-primary" type="button" :disabled="busy" @click="generate">{{ busy ? '申请中…' : code ? '重新生成' : '申请绑定码' }}</button></template></ProfileDialog></template>
