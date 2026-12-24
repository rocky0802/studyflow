import { computed, reactive, watch } from 'vue';
import { defineStore } from 'pinia';
import type { AppSettings, ThemeMode } from '../types/settings.types';

const STORAGE_KEY = 'studyflow.ui-settings.v1';
const LEGACY_THEME_KEY = 'studyflow.theme';
const LEGACY_SIDEBAR_KEY = 'studyflow.sidebar.collapsed';

export const defaultSettings: AppSettings = {
  version: 1,
  weather: { enabled: true, city: '', unit: 'celsius' },
  general: { language: 'zh-CN', timezone: 'Asia/Shanghai', defaultHome: '/chat', restoreLastPage: false, confirmDelete: true },
  appearance: { typographyVersion: 1, theme: 'system', accentColor: '#5c70e8', fontSize: 14, chatFontSize: 16, compactLayout: false, sidebarDefaultExpanded: true, animations: true },
  modelPreferences: { chat: '', vision: '', embedding: '', rerank: '', asr: '', ocr: '', summary: '', bot: '', scheduler: '' },
  chat: { sendShortcut: 'enter', streaming: true, autoTitle: true, markdown: true, math: true, codeHighlight: true, showModel: true, showTokens: false, showLatency: false, systemPrompt: '', temperature: 0.7, topP: 0.9, contextStrategy: 'balanced' },
  learning: { dailyGoalMinutes: 60, teachingStyle: 'step-by-step', summaryDetail: 'balanced', knowledgeFormat: 'outline', reviewTime: '20:00', autoKnowledgePoints: true, autoReviewSuggestions: true, memoryConsent: false },
  notifications: { inApp: true, browser: false, qqBot: false, taskReminder: true, taskSuccess: true, taskFailure: true, knowledgeReady: true, recordingReady: true, ocrReady: true, modelError: true, sound: false, doNotDisturb: false, dndStart: '22:00', dndEnd: '08:00' }
};

function cloneDefaults(): AppSettings {
  return structuredClone(defaultSettings);
}

function mergeSettings(input: unknown): AppSettings {
  const next = cloneDefaults();
  if (!input || typeof input !== 'object') return next;
  const source = input as Partial<AppSettings>;
  for (const section of ['general', 'appearance', 'modelPreferences', 'chat', 'learning', 'notifications', 'weather'] as const) {
    const value = source[section];
    if (!value || typeof value !== 'object') continue;
    for (const key of Object.keys(next[section]) as Array<keyof typeof next[typeof section]>) {
      const candidate = value[key];
      if (typeof candidate === typeof next[section][key]) Object.assign(next[section], { [key]: candidate });
    }
  }
  // Old controls enlarged an undersized UI (9–11px). Reset that compensation
  // once when adopting the unified 14px system; subsequent preferences persist.
  if (source.appearance && source.appearance.typographyVersion !== 1) {
    next.appearance.fontSize = 14;
    next.appearance.chatFontSize = 16;
  }
  next.appearance.typographyVersion = 1;
  next.appearance.fontSize = Number.isFinite(next.appearance.fontSize) ? Math.min(20, Math.max(14, next.appearance.fontSize)) : 14;
  next.appearance.chatFontSize = Number.isFinite(next.appearance.chatFontSize) ? Math.min(20, Math.max(14, next.appearance.chatFontSize)) : 16;
  return next;
}

export function normalizeImportedSettings(input: unknown) {
  return mergeSettings(input);
}

function loadSettings(): AppSettings {
  try {
    const stored = localStorage.getItem(STORAGE_KEY);
    const loaded = mergeSettings(stored ? JSON.parse(stored) : undefined);
    if (!stored) {
      if (localStorage.getItem(LEGACY_THEME_KEY) === 'dark') loaded.appearance.theme = 'dark';
      if (localStorage.getItem(LEGACY_SIDEBAR_KEY) === 'true') loaded.appearance.sidebarDefaultExpanded = false;
    }
    return loaded;
  } catch {
    return cloneDefaults();
  }
}

export const useSettingsStore = defineStore('studyflow-settings', () => {
  const settings = reactive<AppSettings>(loadSettings());
  const systemPrefersDark = reactive({ value: false });
  const resolvedTheme = computed(() => settings.appearance.theme === 'system' ? (systemPrefersDark.value ? 'dark' : 'light') : settings.appearance.theme);
  let initialized = false;
  let mediaQuery: MediaQueryList | undefined;

  function applyAppearance() {
    const root = document.documentElement;
    root.dataset.theme = resolvedTheme.value;
    root.dataset.compact = settings.appearance.compactLayout ? 'true' : 'false';
    root.dataset.motion = settings.appearance.animations ? 'on' : 'off';
    root.style.setProperty('--accent', settings.appearance.accentColor);
    root.style.setProperty('--accent-soft', `color-mix(in srgb, ${settings.appearance.accentColor} 12%, transparent)`);
    root.style.setProperty('--interface-font-scale', String(settings.appearance.fontSize / 14));
    root.style.setProperty('--chat-font-size', `${settings.appearance.chatFontSize / settings.appearance.fontSize}rem`);
    root.style.removeProperty('--app-font-size');
    root.style.removeProperty('--ui-font-scale');
  }

  function persistSettings() {
    const localSettings = { version: settings.version, general: settings.general, appearance: settings.appearance, weather: settings.weather };
    localStorage.setItem(STORAGE_KEY, JSON.stringify(localSettings));
    applyAppearance();
  }

  function resetSettings() {
    Object.assign(settings, cloneDefaults());
    persistSettings();
  }

  function setTheme(theme: ThemeMode) {
    settings.appearance.theme = theme;
  }

  function initialize() {
    if (initialized || typeof window === 'undefined') return;
    initialized = true;
    mediaQuery = window.matchMedia('(prefers-color-scheme: dark)');
    systemPrefersDark.value = mediaQuery.matches;
    mediaQuery.addEventListener('change', event => {
      systemPrefersDark.value = event.matches;
      if (settings.appearance.theme === 'system') applyAppearance();
    });
    watch(settings, persistSettings, { deep: true });
    applyAppearance();
  }

  initialize();
  return { settings, resolvedTheme, defaultSettings, persistSettings, resetSettings, setTheme };
});
