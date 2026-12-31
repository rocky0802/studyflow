import { ref } from 'vue';
import { useUserStore } from '@/modules/auth/stores/user.store';
import { profileApi, profileDemoMode } from '../api/profile.api';
import { createProfilePreview } from '../mocks/profile.mock';
import type { UserStatistics } from '../types/profile.types';
import { errorText } from './useProfileUi';

export function useProfile() {
  const user = useUserStore();
  const statistics = ref<UserStatistics | null>(null);
  const loading = ref(!profileDemoMode); const error = ref('');
  const statisticsLoading = ref(!profileDemoMode); const statisticsError = ref('');
  let version = 0; let statsVersion = 0;
  async function load() {
    if (profileDemoMode) return;
    const request = ++version; const identity = user.profile.id;
    const current = () => request === version && (identity === user.profile.id || !identity);
    loading.value = true; error.value = '';
    try { const profile = await profileApi.me(); if (current()) user.updateProfile(profile); }
    catch (e) { if (current()) error.value = errorText(e); }
    finally { if (request === version) loading.value = false; }
  }
  async function loadStatistics() {
    if (profileDemoMode) return;
    const request = ++statsVersion; const identity = user.profile.id;
    const current = () => request === statsVersion && (identity === user.profile.id || !identity);
    statisticsLoading.value = true; statisticsError.value = ''; statistics.value = null;
    try { const result = await profileApi.statistics(); if (current()) statistics.value = result; }
    catch (e) { if (current()) statisticsError.value = errorText(e); }
    finally { if (request === statsVersion) statisticsLoading.value = false; }
  }
  return { user, statistics, loading, error, statisticsLoading, statisticsError, load, loadStatistics,
    dispose: () => { version++; statsVersion++; } };
}

export function useProfileEditor() {
  const user = useUserStore(); const preview = createProfilePreview();
  const saving = ref(false); const error = ref('');
  async function save(username: string, bio: string) {
    if (saving.value) return false;
    const name = (username ?? '').trim();
    bio = bio ?? '';
    if (Array.from(name).length < 2 || Array.from(name).length > 20 || /[\p{Cc}\p{Cf}]/u.test(name)) { error.value = '用户名需要为 2～20 个字符，不能包含控制字符。'; return false; }
    if (Array.from(bio).length > 200) { error.value = '个人简介不能超过 200 个字符。'; return false; }
    saving.value = true; error.value = '';
    const identity = user.profile.id;
    try {
      const value = profileDemoMode ? await preview.saveProfile(user.profile, { username: name, bio }) : await profileApi.update({ username: name, bio });
      if (identity !== user.profile.id) return false;
      user.updateProfile(value, !profileDemoMode); return true;
    } catch (e) { error.value = errorText(e); return false; }
    finally { saving.value = false; }
  }
  return { saving, error, save };
}
