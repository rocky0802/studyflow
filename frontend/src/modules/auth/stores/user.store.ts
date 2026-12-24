import { computed, ref } from 'vue';
import { defineStore } from 'pinia';
import { storageKeys } from '@/shared/constants/storageKeys';
import type { LoginCredentials, UserProfile } from '../types/auth';
import { profileApi, profileDemoMode } from '@/modules/profile/api/profile.api';

function readIdentity(): UserProfile {
  const name = sessionStorage.getItem(storageKeys.userDisplayName) || '';
  return { id: sessionStorage.getItem('studyflow.user.id') || '', username: name.includes('@') ? '' : name, email: sessionStorage.getItem('studyflow.user.email') || '' };
}

/** One reactive identity for navigation, greetings and account management. */
export const useUserStore = defineStore('studyflow-user', () => {
  const profile = ref<UserProfile>(readIdentity());
  let generation = 0;
  async function initialize() {
    if (profileDemoMode) return;
    const request = generation; const token = localStorage.getItem(storageKeys.accessToken);
    if (!token) return;
    try { const value = await profileApi.me(); if (request === generation && token === localStorage.getItem(storageKeys.accessToken)) updateProfile(value); }
    catch { /* The account page provides visible error and retry controls. */ }
  }
  const displayName = computed(() => profile.value.username || 'StudyFlow 用户');
  const initials = computed(() => Array.from(displayName.value)[0]?.toUpperCase() || 'S');
  function updateProfile(value: UserProfile, persist = true) {
    const username = value.username ?? '';
    profile.value = {
      ...value,
      username: username === value.email ? '' : username,
      email: value.email ?? '',
      bio: value.bio ?? '',
      avatar: value.avatar ?? value.avatarUrl ?? undefined
    };
    if (persist) {
      sessionStorage.setItem(storageKeys.userDisplayName, profile.value.username);
      sessionStorage.setItem('studyflow.user.email', value.email);
      sessionStorage.setItem('studyflow.user.id', value.id);
    }
  }
  function authenticate(value: LoginCredentials) {
    generation++;
    updateProfile(value.user || { id: value.userId || '', username: value.username || '', email: value.email || '' });
  }
  function reset() { generation++; profile.value = { id: '', username: '', email: '' }; }
  return { profile, displayName, initials, updateProfile, authenticate, initialize, reset };
});
