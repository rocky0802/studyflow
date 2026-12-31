import { storageKeys } from '@/shared/constants/storageKeys';
import { useUserStore } from '../stores/user.store';
import { useLearningProfileStore } from '@/modules/profile/composables/useLearningProfile';
import { useSettingsStore } from '@/modules/settings/stores/settings.store';
import { useProviderStore } from '@/modules/provider/stores/provider.store';
import { useNotificationStore } from '@/modules/notification/stores/notification.store';

export function clearSession() {
  useUserStore().reset();
  useLearningProfileStore().reset();
  useSettingsStore().clearLocation();
  useProviderStore().reset();
  useNotificationStore().resetNotificationState();
  localStorage.removeItem(storageKeys.accessToken);
  localStorage.removeItem(storageKeys.refreshToken);
  sessionStorage.removeItem(storageKeys.userDisplayName);
  sessionStorage.removeItem('studyflow.user.email');
  sessionStorage.removeItem('studyflow.user.id');
}
