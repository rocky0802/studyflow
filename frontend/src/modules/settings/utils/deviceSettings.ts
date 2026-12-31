import type { AppSettings } from '../types/settings.types';

export function deviceSettings(settings: AppSettings) {
  const { defaultHome, restoreLastPage } = settings.general;
  const { theme, accentColor, fontSize, chatFontSize, compactLayout, sidebarDefaultExpanded, animations } = settings.appearance;
  return {
    version: 1 as const,
    general: { defaultHome, restoreLastPage },
    appearance: { theme, accentColor, fontSize, chatFontSize, compactLayout, sidebarDefaultExpanded, animations }
  };
}

function object(value: unknown): Record<string, unknown> {
  return value && typeof value === 'object' && !Array.isArray(value) ? value as Record<string, unknown> : {};
}

export function parseDeviceSettings(value: unknown): ReturnType<typeof deviceSettings> {
  const { version, general, appearance } = object(value);
  const { defaultHome, restoreLastPage } = object(general);
  const { theme, accentColor, fontSize, chatFontSize, compactLayout, sidebarDefaultExpanded, animations } = object(appearance);
  if (version !== 1 || (defaultHome !== '/chat' && defaultHome !== '/dashboard') || typeof restoreLastPage !== 'boolean'
    || (theme !== 'light' && theme !== 'dark' && theme !== 'system')
    || typeof accentColor !== 'string' || !/^#[0-9a-f]{6}$/i.test(accentColor)
    || typeof fontSize !== 'number' || !Number.isInteger(fontSize) || fontSize < 12 || fontSize > 20
    || (chatFontSize !== 14 && chatFontSize !== 16 && chatFontSize !== 18 && chatFontSize !== 20)
    || typeof compactLayout !== 'boolean' || typeof sidebarDefaultExpanded !== 'boolean' || typeof animations !== 'boolean') {
    throw new Error('文件版本或本机设置无效，请使用当前版本导出的设置文件。');
  }
  return {
    version: 1,
    general: { defaultHome, restoreLastPage },
    appearance: { theme, accentColor, fontSize, chatFontSize, compactLayout, sidebarDefaultExpanded, animations }
  };
}
