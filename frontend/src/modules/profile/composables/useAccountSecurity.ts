import { ref } from 'vue';
import { profileApi, profileDemoMode, requireProfileBackend } from '../api/profile.api';
import type { LoginRecord, LoginSession } from '../types/profile.types';
import { errorText, useProfileUi } from './useProfileUi';
export function useAccountSecurity() {
  const ui = useProfileUi(); const sessions = ref<LoginSession[]>([]); const history = ref<LoginRecord[]>([]);
  const loading = ref(false); const historyLoading = ref(false); const error = ref(''); const historyError = ref(''); const page = ref(1); const total = ref(0); const revoking = ref('');
  async function loadHistory(nextPage = page.value) {
    if (historyLoading.value) return; historyLoading.value = true; historyError.value = '';
    try { if (profileDemoMode) return; const result = await profileApi.history(nextPage); history.value = result.items; total.value = result.total; page.value = nextPage; }
    catch (e) { historyError.value = errorText(e); } finally { historyLoading.value = false; }
  }
  async function load() {
    loading.value = true; error.value = '';
    try { if (!profileDemoMode) sessions.value = await profileApi.sessions(); } catch (e) { error.value = errorText(e); }
    await loadHistory(); loading.value = false;
  }
  async function revoke(session: LoginSession) {
    if (session.current || revoking.value) return;
    if (!await ui.confirm({ title: '退出此设备？', message: `「${session.deviceName}」上的会话将由服务器撤销，该设备需要重新登录。`, confirmText: '退出设备', danger: true })) return;
    revoking.value = session.id; error.value = '';
    try { requireProfileBackend(); await profileApi.revokeSession(session.id); sessions.value = sessions.value.filter(v => v.id !== session.id); ui.notify('该设备已退出登录'); }
    catch (e) { error.value = errorText(e); } finally { revoking.value = ''; }
  }
  async function revokeOthers() {
    if (revoking.value || !await ui.confirm({ title: '退出其他所有设备？', message: '仅保留当前会话，其他设备需要重新登录。', confirmText: '退出其他设备', danger: true })) return;
    revoking.value = 'others';
    try { requireProfileBackend(); await profileApi.revokeOthers(); await load(); ui.notify('其他设备已退出登录'); }
    catch (e) { error.value = errorText(e); }
    finally { revoking.value = ''; }
  }
  return { sessions, history, loading, historyLoading, error, historyError, page, total, revoking, load, loadHistory, revoke, revokeOthers };
}
