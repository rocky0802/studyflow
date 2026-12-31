import { useRouter } from 'vue-router';
import { clearSession } from '@/modules/auth/composables/clearSession';
import { useRecordingStore } from '@/modules/recording/stores/recording.store';
import { storageKeys } from '@/shared/constants/storageKeys';
import { requireProfileBackend } from '../api/profile.api';

export function useAccountChange() {
  const router = useRouter();
  const token = localStorage.getItem(storageKeys.accessToken);
  const current = () => !!token && token === localStorage.getItem(storageKeys.accessToken);

  function check(willSignOut = true) {
    requireProfileBackend();
    if (!current()) throw new Error('登录状态已变更，请重新打开个人中心。');
    const recording = useRecordingStore();
    if (willSignOut && (recording.isLive || recording.status === 'saving')) {
      throw new Error('请先结束录音并等待保存完成，再执行此操作。');
    }
  }

  async function signOut(change: 'password' | 'email' | 'deletion') {
    if (!current()) return;
    if (change !== 'password') localStorage.removeItem(storageKeys.rememberedUserName);
    clearSession();
    await router.replace({ path: '/login', query: { reauth: '1', change } });
  }
  return { current, check, signOut };
}
