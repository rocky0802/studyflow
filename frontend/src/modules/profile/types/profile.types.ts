export type { UserProfile } from '@/modules/auth/types/auth';
export type ProfileTab = 'personal' | 'security' | 'bindings' | 'learning' | 'data';
export interface LearningProfile {
  school: string; educationLevel: string; major: string; grade: string;
  learningDirections: string[]; learningGoals: string[]; goalDescription: string;
  dailyTargetMinutes: number | null; preferredStudyPeriods: string[];
  knowledgeLevel: string; learningStyles: string[]; personalizationEnabled: boolean;
  answerDetail: string; practicalExamples: boolean; codeExamples: boolean;
  reviewQuestions: boolean; adaptiveDifficulty: boolean;
}
export interface UserStatistics { totalStudyMinutes: number | null; totalConversations: number | null; totalNotes: number | null; completedTasks: number | null }
export interface AccountBinding { id: string; platform: 'qq' | 'wechat'; status: 'bound' | 'unbound' | 'pending'; maskedIdentifier?: string; boundAt?: string }
export interface LoginSession { id: string; deviceName: string; browser?: string; operatingSystem?: string; lastActiveAt: string; current: boolean }
export interface LoginRecord { id: string; loginAt: string; deviceName: string; success: boolean; maskedIp: string }
export interface PageResult<T> { items: T[]; total: number }
export interface BindingCode { code: string; command: string; expiresAt: string }
export interface PasswordChangeRequest { currentPassword: string; newPassword: string }
export interface EmailChangeRequest { currentPassword: string; newEmail: string }
export type DataKind = 'conversations' | 'knowledge' | 'notes' | 'recordings' | 'ocr' | 'tasks';
export type DataCounts = Record<DataKind, number | null>;
export interface ExportRequest { types: DataKind[]; format: 'json' | 'markdown' | 'zip' }
export interface ExportJob { id: string; status: 'pending' | 'processing' | 'completed' | 'failed'; downloadUrl?: string; message?: string }
export interface DeletionChallenge { requestId: string; expiresAt: string }
