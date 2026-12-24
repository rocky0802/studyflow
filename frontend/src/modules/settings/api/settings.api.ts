import type { AppSettings } from '../types/settings.types';

// 业务设置接口尚未由 Spring Boot 提供。这个仓库仅负责本地界面偏好，后续可替换为真实 API。
export async function saveSettingsMock(_settings: AppSettings): Promise<void> {
  await Promise.resolve();
}
