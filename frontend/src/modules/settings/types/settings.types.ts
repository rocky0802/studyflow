export type ThemeMode = 'light' | 'dark' | 'system';
export type Language = 'zh-CN' | 'en-US';
export type SendShortcut = 'enter' | 'ctrl-enter';
export type TeachingStyle = 'direct' | 'socratic' | 'step-by-step';
export type SummaryDetail = 'brief' | 'balanced' | 'detailed';
export type KnowledgeFormat = 'outline' | 'markdown' | 'qa';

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
  summary: string;
  bot: string;
  scheduler: string;
}

export interface ChatSettings {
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
  temperature: number;
  topP: number;
  contextStrategy: 'balanced' | 'recent' | 'full';
}

export interface LearningSettings {
  dailyGoalMinutes: number;
  teachingStyle: TeachingStyle;
  summaryDetail: SummaryDetail;
  knowledgeFormat: KnowledgeFormat;
  reviewTime: string;
  autoKnowledgePoints: boolean;
  autoReviewSuggestions: boolean;
  memoryConsent: boolean;
}

export interface NotificationSettings {
  inApp: boolean;
  browser: boolean;
  qqBot: boolean;
  taskReminder: boolean;
  taskSuccess: boolean;
  taskFailure: boolean;
  knowledgeReady: boolean;
  recordingReady: boolean;
  ocrReady: boolean;
  modelError: boolean;
  sound: boolean;
  doNotDisturb: boolean;
  dndStart: string;
  dndEnd: string;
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
  notifications: NotificationSettings;
  weather: WeatherSettings;
}

export interface WeatherSettings {
  enabled: boolean;
  city: string;
  unit: 'celsius' | 'fahrenheit';
}
