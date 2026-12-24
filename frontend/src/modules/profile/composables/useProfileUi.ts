import { inject, type InjectionKey } from 'vue';
export interface Confirmation { title: string; message: string; confirmText?: string; danger?: boolean }
export interface ProfileUi { notify: (message: string) => void; confirm: (options: Confirmation) => Promise<boolean> }
export const profileUiKey: InjectionKey<ProfileUi> = Symbol('profile-ui');
export function useProfileUi() { const ui = inject(profileUiKey); if (!ui) throw new Error('Profile UI provider missing'); return ui; }
export function errorText(error: unknown) { return error instanceof Error ? error.message : '操作失败，请稍后重试。'; }
export function formatDate(value?: string) { if (!value || Number.isNaN(Date.parse(value))) return '暂无数据'; return new Intl.DateTimeFormat('zh-CN', { year: 'numeric', month: '2-digit', day: '2-digit' }).format(new Date(value)); }
