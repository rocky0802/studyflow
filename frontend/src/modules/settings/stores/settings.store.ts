import { computed, reactive, ref, watch } from 'vue';
import { defineStore } from 'pinia';
import type { AppSettings, ThemeMode } from '../types/settings.types';
import { locationApi } from '@/modules/location/api/location.api';
import { locateCurrentCity } from '@/modules/location/services/geolocation.service';
import { storageKeys } from '@/shared/constants/storageKeys';
import type { LocationDraft, UserLocation } from '@/modules/location/types/location.types';
import { getChatSettings, saveChatSettings, resetChatSettings } from '../api/settings.api';

const STORAGE_KEY = 'studyflow.ui-settings.v1';
const LEGACY_THEME_KEY = 'studyflow.theme';
const LEGACY_SIDEBAR_KEY = 'studyflow.sidebar.collapsed';

export const defaultSettings: AppSettings = {
  version: 1,
  weather: { enabled: true, city: '', unit: 'celsius', countryCode: '', province: '', cityCode: '', timezone: '', source: '', locationUpdatedAt: '' },
  general: { language: 'zh-CN', timezone: 'Asia/Shanghai', defaultHome: '/chat', restoreLastPage: false, confirmDelete: true },
  appearance: { typographyVersion: 1, theme: 'system', accentColor: '#5c70e8', fontSize: 14, chatFontSize: 16, compactLayout: false, sidebarDefaultExpanded: true, animations: true },
  modelPreferences: { chat: '', vision: '', image: '', embedding: '', rerank: '', asr: '', ocr: '' },
  chat: { revision: 0, sendShortcut: 'enter', streaming: true, autoTitle: true, markdown: true, math: true, codeHighlight: true, showModel: true, showTokens: false, showLatency: false, systemPrompt: '', temperature: null, topP: null, contextWindow: null, maxOutputTokens: null, contextStrategy: 'balanced' },
  learning: { revision: 0, timezone: 'Asia/Shanghai', dailyGoalMinutes: 60, teachingStyle: 'step-by-step', summaryDetail: 'balanced', knowledgeFormat: 'outline', reviewTime: '20:00', autoKnowledgePoints: false, autoReviewSuggestions: true, memoryConsent: false },
};

function cloneDefaults(): AppSettings {
  return structuredClone(defaultSettings);
}

function mergeSettings(input: unknown): AppSettings {
  const next = cloneDefaults();
  if (!input || typeof input !== 'object') return next;
  const source = input as Partial<AppSettings>;
  for (const section of ['general', 'appearance', 'modelPreferences', 'chat', 'learning', 'weather'] as const) {
    const value = source[section];
    if (!value || typeof value !== 'object') continue;
    for (const key of Object.keys(next[section]) as Array<keyof typeof next[typeof section]>) {
      const candidate = value[key];
      if (typeof candidate === typeof next[section][key]) Object.assign(next[section], { [key]: candidate });
    }
  }
  // Drop obsolete legacy ranges without discarding supported saved sizes.
  if (source.appearance?.typographyVersion !== 1 &&
      (!Number.isInteger(next.appearance.fontSize) || next.appearance.fontSize < 12 || next.appearance.fontSize > 20)) {
    next.appearance.fontSize = defaultSettings.appearance.fontSize;
  }
  next.appearance.typographyVersion = 1;
  next.appearance.fontSize = Number.isFinite(next.appearance.fontSize) ? Math.min(20, Math.max(12, Math.round(next.appearance.fontSize))) : defaultSettings.appearance.fontSize;
  if (![14, 16, 18, 20].includes(next.appearance.chatFontSize)) next.appearance.chatFontSize = defaultSettings.appearance.chatFontSize;
  if (!['system', 'light', 'dark'].includes(next.appearance.theme)) next.appearance.theme = defaultSettings.appearance.theme;
  if (!/^#[0-9a-f]{6}$/i.test(next.appearance.accentColor)) next.appearance.accentColor = defaultSettings.appearance.accentColor;
  return next;
}

export function normalizeImportedSettings(input: unknown) {
  return mergeSettings(input);
}

function loadSettings(): AppSettings {
  try {
    const stored = localStorage.getItem(STORAGE_KEY);
    const loaded = mergeSettings(stored ? JSON.parse(stored) : undefined);
    loaded.learning = { ...defaultSettings.learning };
    // Legacy local settings belong to the device, not necessarily this account.
    loaded.weather = { ...defaultSettings.weather, enabled: loaded.weather.enabled, unit: loaded.weather.unit };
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
  let locationSync: Promise<void> | null = null;
  let locationRequestId = 0;
  const cityOperation = ref<'manual' | 'locate' | null>(null);
  let sessionGeneration = 0;
  let mediaQuery: MediaQueryList | undefined;
  let chatSync: Promise<void> | null = null;
  let chatInitialized = false;
  const chatSaving = ref(false);

  function applyAppearance() {
    const root = document.documentElement;
    root.dataset.theme = resolvedTheme.value;
    root.dataset.compact = settings.appearance.compactLayout ? 'true' : 'false';
    root.dataset.motion = settings.appearance.animations ? 'on' : 'off';
    root.style.setProperty('--accent-choice', settings.appearance.accentColor);
    root.style.setProperty('--ui-font-size', `${settings.appearance.fontSize}px`);
    root.style.setProperty('--chat-font-size', `${settings.appearance.chatFontSize}px`);
  }

  function persistSettings() {
    const { enabled, unit } = settings.weather;
    const localSettings = { version: settings.version, general: settings.general, appearance: settings.appearance, chat: settings.chat, weather: { enabled, unit } };
    applyAppearance();
    try { localStorage.setItem(STORAGE_KEY, JSON.stringify(localSettings)); }
    catch { /* The current appearance remains usable when storage is unavailable. */ }
  }

  function resetSettings() {
    const defaults = cloneDefaults();
    defaults.weather = { ...settings.weather, enabled: defaults.weather.enabled, unit: defaults.weather.unit };
    Object.assign(settings, defaults);
    persistSettings();
  }

  async function syncChatSettings(force = false) {
    if (chatSync) return chatSync;
    if (chatInitialized && !force) return;
    chatSync = getChatSettings().then(value => {
      if (!value || !Number.isInteger(value.revision) || typeof value.showModel !== 'boolean') throw new Error('对话设置响应不完整');
      settings.chat = { revision:value.revision, sendShortcut:value.sendShortcut, streaming:value.streaming, autoTitle:value.autoTitle,
        markdown:value.markdown, math:value.math, codeHighlight:value.codeHighlight, showModel:value.showModel, showTokens:value.showTokens,
        showLatency:value.showLatency, systemPrompt:value.systemPrompt, temperature:value.temperature, topP:value.topP,
        contextWindow:value.contextWindow, maxOutputTokens:value.maxOutputTokens, contextStrategy:value.contextStrategy };
      chatInitialized = true;
    }).finally(() => { chatSync = null; });
    return chatSync;
  }
  async function saveChat() {
    chatSaving.value = true;
    try { settings.chat = await saveChatSettings(settings.chat); chatInitialized = true; }
    finally { chatSaving.value = false; }
  }
  async function resetChat() {
    chatSaving.value = true;
    try { settings.chat = await resetChatSettings(settings.chat.revision); chatInitialized = true; }
    finally { chatSaving.value = false; }
  }

  function setTheme(theme: ThemeMode) {
    settings.appearance.theme = theme;
  }

  function applyLocation(value: UserLocation | LocationDraft) {
    settings.weather.city = value.city?.trim() || '';
    settings.weather.countryCode = value.countryCode || '';
    settings.weather.province = value.province || '';
    settings.weather.cityCode = value.cityCode || '';
    settings.weather.timezone = value.timezone || '';
    settings.weather.source = value.source || '';
    settings.weather.locationUpdatedAt = value.locationUpdatedAt || '';
  }

  async function saveCity(city?: string): Promise<UserLocation> {
    if (cityOperation.value) throw new Error('正在更新城市，请稍后重试');
    const generation = sessionGeneration;
    const token = localStorage.getItem(storageKeys.accessToken);
    if (!token) throw new Error('请登录后再设置城市');
    cityOperation.value = city === undefined ? 'locate' : 'manual';
    try {
      const saved = await (city === undefined ? locateCurrentCity() : locationApi.saveManual(city.trim()));
      if (generation !== sessionGeneration || token !== localStorage.getItem(storageKeys.accessToken)) {
        throw new Error('登录状态已更改，请重新设置城市');
      }
      if (!saved?.city?.trim()) throw new Error('城市保存失败，请重试');
      locationRequestId++;
      locationSync = null;
      applyLocation(saved);
      return saved;
    } finally {
      if (generation === sessionGeneration) cityOperation.value = null;
    }
  }

  function clearLocation() {
    settings.learning = { ...defaultSettings.learning };
    locationRequestId += 1;
    sessionGeneration++;
    cityOperation.value = null;
    locationSync = null;
    const { enabled, unit } = settings.weather;
    settings.weather = { ...defaultSettings.weather, enabled, unit };
  }

  async function syncUserLocation(): Promise<void> {
    if (locationSync) return locationSync;
    const token = localStorage.getItem(storageKeys.accessToken);
    if (!token) return clearLocation();
    const requestId = ++locationRequestId;
    locationSync = locationApi.current().then(value => {
      if (requestId === locationRequestId && token === localStorage.getItem(storageKeys.accessToken)) applyLocation(value);
    }).finally(() => {
      if (requestId === locationRequestId) locationSync = null;
    });
    return locationSync;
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
    persistSettings();
  }

  initialize();
  return {
    settings,
    chatSaving,
    syncChatSettings,
    saveChat,
    resetChat,
    resolvedTheme,
    defaultSettings,
    persistSettings,
    resetSettings,
    setTheme,
    cityOperation,
    saveCity,
    clearLocation,
    syncUserLocation
  };
});
