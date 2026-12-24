export type RecordingStatus = 'idle' | 'requesting' | 'recording' | 'paused' | 'saving' | 'completed' | 'error';
export type RecordingScene = '课堂学习' | '学术讲座' | '科研讨论' | '小组学习' | '个人学习' | '其他场景';

export interface RecordingBookmark {
  id: string;
  timestampMs: number;
  title: string;
  type: string;
  remark?: string;
  createdAt: string;
}

export interface RecordingRecord {
  id: string;
  title: string;
  course: string;
  scene: RecordingScene;
  durationMs: number;
  sizeBytes: number;
  createdAt: string;
  mimeType: string;
  audioUrl?: string;
  bookmarks: RecordingBookmark[];
  transcriptionStatus: 'unavailable' | 'waiting' | 'processing' | 'completed' | 'failed';
  summaryStatus: 'unavailable' | 'waiting' | 'completed' | 'failed';
  language?: string;
  transcriptText?: string | null;
  summaryText?: string | null;
  lastError?: string | null;
}

export interface RecordingDraft {
  title: string;
  course: string;
  scene: RecordingScene;
  language: string;
  realtimeTranscription: boolean;
  autoTranscription: boolean;
  autoSummary: boolean;
}

export interface RecordingStatistics {
  total: number;
  durationMs: number;
  transcribed: number;
  summarized: number;
}
