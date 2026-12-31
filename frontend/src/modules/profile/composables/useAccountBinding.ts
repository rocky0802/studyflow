import { onBeforeUnmount, onMounted, ref } from 'vue';
import { profileApi, profileDemoMode, requireProfileBackend } from '../api/profile.api';
import type { AccountBinding, BindingCode, BindingBot } from '../types/profile.types';
import { errorText, useProfileUi } from './useProfileUi';
export function useAccountBinding() {
  const ui = useProfileUi(); const bindings = ref<AccountBinding[]>([]); const error = ref(''); const loading = ref(false);
  async function load() { loading.value = true; error.value = ''; try { if (!profileDemoMode) bindings.value = await profileApi.bindings(); } catch (e) { error.value = errorText(e); } finally { loading.value = false; } }
  async function unbind() {
    if (loading.value || !await ui.confirm({ title: '解除 QQ 绑定？', message: '解除后，QQ 学习助手将失去访问此账户知识库、笔记和对话的关联权限。后端将撤销关联授权。', confirmText: '解除绑定', danger: true })) return;
    loading.value = true; error.value = '';
    try { requireProfileBackend(); await profileApi.unbindQQ(); await load(); ui.notify('QQ 账号已解绑'); } catch (e) { error.value = errorText(e); } finally { loading.value = false; }
  }
  return { bindings, error, loading, load, unbind };
}
export function useQQBinding(onBound: (binding: AccountBinding) => void) {
  const code = ref<BindingCode | null>(null); const remaining = ref(0); const error = ref(''); const busy = ref(false); const checking = ref(false);
  let timer: ReturnType<typeof setTimeout> | undefined; let disposed = false; let ticks = 0;
  const bots = ref<BindingBot[]>([]); const selected = ref('');
  let deadline = 0;
  function stop() { clearTimeout(timer); }
  async function refresh() {
    if (checking.value || disposed) return;
    checking.value = true; error.value = '';
    try { requireProfileBackend(); const value = await profileApi.qqStatus(); if (!disposed && value.status === 'bound') { stop(); onBound(value); return true; } }
    catch (e) { if (!disposed) error.value = errorText(e); } finally { checking.value = false; }
    return false;
  }
  function tick() {
    stop(); if (!code.value || disposed) return;
    remaining.value = Math.max(0, Math.ceil((deadline - performance.now()) / 1000));
    if (!remaining.value) { void refresh(); return; }
    timer = setTimeout(async () => { ticks++; if (ticks % 5 === 0 && await refresh()) return; tick(); }, 1000);
  }
  async function loadBots() {
    if (busy.value || disposed) return;
    busy.value = true; error.value = ''; selected.value = ''; bots.value = [];
    try {
      requireProfileBackend();
      bots.value = await profileApi.qqBots();
      const eligible = bots.value.filter(b => b.available);
      if (!bots.value.length) error.value = '本账号没有 QQ 官方机器人。';
      if (eligible.length === 1) selected.value = eligible[0].botId;
    } catch (e) { error.value = errorText(e); } finally { busy.value = false; }
    if (selected.value && !disposed) await generate();
  }
  async function generate() {
    if (!selected.value) return;
    if (busy.value) return; busy.value = true; error.value = ''; stop(); code.value = null;
    try {
      requireProfileBackend();
      const start = performance.now(); const result = await profileApi.qqCode(selected.value);
      deadline = start + (Date.parse(result.expiresAt) - Date.parse(result.serverNow));
      if (!Number.isFinite(deadline) || deadline <= performance.now() || !result.code || !result.command || result.botId !== selected.value) throw new Error('服务器返回的绑定码无效，请重新申请。');
      if (!disposed) { code.value = result; ticks = 0; tick(); }
    }
    catch (e) { if (!disposed) error.value = errorText(e); } finally { busy.value = false; }
  }
  onBeforeUnmount(() => { disposed = true; stop(); code.value = null; });
  onMounted(loadBots);
  return { code, remaining, error, busy, checking, generate, refresh, bots, selected, loadBots };
}
