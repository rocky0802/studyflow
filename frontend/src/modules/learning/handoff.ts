import { storageKeys } from '@/shared/constants/storageKeys';

let pending: { token: string | null; text: string } | undefined;

export function stageLearningTask(text: string) {
  pending = { token: localStorage.getItem(storageKeys.accessToken), text: text.trim().slice(0, 1000) };
}

export function takeLearningTask() {
  const item = pending;
  pending = undefined;
  return item?.token === localStorage.getItem(storageKeys.accessToken) ? item?.text : undefined;
}
