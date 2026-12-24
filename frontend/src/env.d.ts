/// <reference types="vite/client" />

interface ImportMetaEnv {
  readonly VITE_PROFILE_MODE?: 'demo' | 'api';
  readonly VITE_API_BASE_URL: string;
  readonly VITE_BACKEND_URL: string;
  readonly VITE_NOTIFICATION_MODE?: 'demo' | 'api';
  readonly VITE_AI_MODE?: 'demo' | 'api';
  readonly VITE_OCR_DEMO?: 'true' | 'false';
  readonly VITE_NOTIFICATION_POLL_INTERVAL?: string;
}

interface ImportMeta {
  readonly env: ImportMetaEnv;
}
