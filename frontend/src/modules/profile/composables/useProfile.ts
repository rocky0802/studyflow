import { ref } from 'vue';
import { useUserStore } from '@/modules/auth/stores/user.store';
import { profileApi, profileDemoMode } from '../api/profile.api';
import { createProfilePreview } from '../mocks/profile.mock';
import type { UserStatistics } from '../types/profile.types';
import { errorText } from './useProfileUi';

export function useProfile() {
  const user = useUserStore();
  const statistics = ref<UserStatistics | null>(null);
  const loading = ref(false); const error = ref(''); const statisticsError = ref('');
  let version = 0;
  async function load() {
    const request = ++version; loading.value = true; error.value = ''; statisticsError.value = '';
    if (profileDemoMode) { loading.value = false; return; }
    const results = await Promise.allSettled([profileApi.me(), profileApi.statistics()]);
    if (request !== version) return;
    if (results[0].status === 'fulfilled') user.updateProfile(results[0].value); else error.value = errorText(results[0].reason);
    if (results[1].status === 'fulfilled') statistics.value = results[1].value; else statisticsError.value = errorText(results[1].reason);
    loading.value = false;
  }
  return { user, statistics, loading, error, statisticsError, load, dispose: () => { version++; } };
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
    try {
      const value = profileDemoMode ? await preview.saveProfile(user.profile, { username: name, bio }) : await profileApi.update({ username: name, bio });
      user.updateProfile(value, !profileDemoMode); return true;
    } catch (e) { error.value = errorText(e); return false; }
    finally { saving.value = false; }
  }
  return { saving, error, save };
}
