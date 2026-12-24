import { onBeforeUnmount, ref } from 'vue';
import { profileApi, profileDemoMode, requireProfileBackend } from '../api/profile.api';
import type { AccountBinding, BindingCode } from '../types/profile.types';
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
    remaining.value = Math.max(0, Math.ceil((Date.parse(code.value.expiresAt) - Date.now()) / 1000));
    if (!remaining.value) return;
    timer = setTimeout(async () => { ticks++; if (ticks % 5 === 0 && !error.value) { const bound = await refresh(); if (bound) return; } tick(); }, 1000);
  }
  async function generate() {
    if (busy.value) return; busy.value = true; error.value = ''; stop(); code.value = null;
    try { requireProfileBackend(); const result = await profileApi.qqCode(); if (!Number.isFinite(Date.parse(result.expiresAt)) || Date.parse(result.expiresAt) <= Date.now() || !result.code || !result.command) throw new Error('服务器返回的绑定码无效，请重新申请。'); if (!disposed) { code.value = result; tick(); } }
    catch (e) { if (!disposed) error.value = errorText(e); } finally { busy.value = false; }
  }
  onBeforeUnmount(() => { disposed = true; stop(); code.value = null; });
  return { code, remaining, error, busy, checking, generate, refresh };
}
