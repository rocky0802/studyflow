export type ThemeMode = 'light' | 'dark' | 'system';
export type Language = 'zh-CN' | 'en-US';
export type SendShortcut = 'enter' | 'ctrl-enter';
export type TeachingStyle = 'direct' | 'socratic' | 'step-by-step' | 'adaptive' | 'case-based';
export type SummaryDetail = 'brief' | 'balanced' | 'detailed';
export type KnowledgeFormat = 'outline' | 'structured-notes' | 'table' | 'qa';

export interface AppearanceSettings {
  typographyVersion: number;
  theme: ThemeMode;
  accentColor: string;
  fontSize: number;
  chatFontSize: number;
  compactLayout: boolean;
  sidebarDefaultExpanded: boolean;
  animations: boolean;
}

export interface ModelPreferences {
  chat: string;
  vision: string;
  embedding: string;
  rerank: string;
  asr: string;
  ocr: string;
  image: string;
}

export interface ChatSettings {
  revision: number;
  sendShortcut: SendShortcut;
  streaming: boolean;
  autoTitle: boolean;
  markdown: boolean;
  math: boolean;
  codeHighlight: boolean;
  showModel: boolean;
  showTokens: boolean;
  showLatency: boolean;
  systemPrompt: string;
  temperature: number | null;
  topP: number | null;
  contextWindow: number | null;
  maxOutputTokens: number | null;
  contextStrategy: 'balanced' | 'recent' | 'full' | 'smart';
}

export interface LearningSettings {
  revision: number;
  timezone: string;
  dailyGoalMinutes: number;
  teachingStyle: TeachingStyle;
  summaryDetail: SummaryDetail;
  knowledgeFormat: KnowledgeFormat;
  reviewTime: string;
  autoKnowledgePoints: boolean;
  autoReviewSuggestions: boolean;
  memoryConsent: boolean;
}

export interface GeneralSettings {
  language: Language;
  timezone: string;
  defaultHome: '/chat' | '/dashboard';
  restoreLastPage: boolean;
  confirmDelete: boolean;
}

export interface AppSettings {
  version: 1;
  general: GeneralSettings;
  appearance: AppearanceSettings;
  modelPreferences: ModelPreferences;
  chat: ChatSettings;
  learning: LearningSettings;
  weather: WeatherSettings;
}

export interface WeatherSettings {
  enabled: boolean;
  city: string;
  unit: 'celsius' | 'fahrenheit';
  countryCode: string;
  province: string;
  cityCode: string;
  timezone: string;
  source: '' | import('@/modules/location/types/location.types').LocationSource;
  locationUpdatedAt: string;
}
