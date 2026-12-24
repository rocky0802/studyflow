export type TaskType = 'reminder' | 'ai' | 'review' | 'knowledge' | 'bot' | 'custom';
export type TaskStatus = 'enabled' | 'paused' | 'running' | 'completed' | 'expired';
export type ExecutionStatus = 'pending' | 'running' | 'success' | 'failed' | 'cancelled' | 'timeout';
export type ScheduleType = 'once' | 'interval' | 'daily' | 'weekly' | 'monthly' | 'cron';
export type NotificationChannel = 'inApp' | 'qqBot' | 'email';
export interface TaskSchedule {
  scheduleType: ScheduleType;
  cronExpression: string;
  timezone: string;
  onceAt: string;
  time: string;
  weekdays: number[];
  monthDay: number;
  interval: number;
  intervalUnit: 'minutes' | 'hours' | 'days';
  startDate: string;
  endDate: string;
  expiresAt: string;
  maxRuns: number | null;
}
export interface TaskDraft extends TaskSchedule {
  name: string;
  description: string;
  type: TaskType;
  enabled: boolean;
  reminderTitle: string;
  reminderContent: string;
  modelConfigId: string;
  prompt: string;
  systemPrompt: string;
  maxTokens: number;
  temperature: number;
  outputFormat: 'markdown' | 'text' | 'json';
  reviewTopic: string;
  learningContent: string;
  reviewGoal: string;
  questionCount: number;
  reviewMethod: 'questions' | 'flashcards' | 'summary';
  knowledgeId: string;
  documentId: string;
  instruction: string;
  outputRequirements: string;
  botId: string;
  recipient: string;
  message: string;
  notificationChannels: NotificationChannel[];
  notificationCondition: 'always' | 'success' | 'failure';
  timeoutSeconds: number;
  retryCount: number;
  retryIntervalSeconds: number;
  allowConcurrent: boolean;
  misfirePolicy: 'skip' | 'fireOnce';
}
export interface ScheduledTask extends TaskDraft {
  id: string;
  status: TaskStatus;
  nextRunAt: string | null;
  lastRunAt: string | null;
  lastRunStatus: ExecutionStatus | null;
  runCount: number;
  createdAt: string;
  updatedAt: string;
}
export interface TaskExecution {
  id: string;
  taskId: string;
  taskName: string;
  taskType: TaskType;
  status: ExecutionStatus;
  triggerType: 'scheduled' | 'manual' | 'retry';
  startedAt: string;
  finishedAt: string | null;
  duration: number | null;
  modelName?: string;
  output: string;
  errorMessage: string | null;
  promptTokens: number | null;
  completionTokens: number | null;
  totalTokens: number | null;
  parameters: Record<string, string | number | boolean | null>;
  notifications: Array<{ channel: NotificationChannel; status: 'sent' | 'failed' | 'not_sent'; message: string }>;
  demo: boolean;
}
export interface TaskTemplate { id: string; name: string; description: string; icon: string; category: TaskType; defaultConfig: Partial<TaskDraft>; unavailableReason?: string }
export interface TaskFilters { keyword: string; type: TaskType | ''; status: TaskStatus | ''; failedOnly: boolean; sort: 'next' | 'updated' | 'created' | 'name' }
export interface ExecutionFilters { keyword: string; status: ExecutionStatus | ''; taskId: string; from: string; to: string }
export interface Page<T> { items: T[]; total: number }
export interface TaskStatistics { total: number; running: number; enabled: number; paused: number; failed: number }
export interface CalendarOccurrence { id: string; taskId: string; taskName: string; type: TaskType; at: string }
export interface CalendarQuery { from: string; to: string; type: TaskType | ''; status: TaskStatus | '' }
export interface SchedulePreview { times: string[]; note: string }
export interface SchedulerCapabilities { types: TaskType[]; channels: NotificationChannel[]; knowledgeConfigured: boolean; botConfigured: boolean; emailConfigured: boolean; researchSearch: boolean }
export interface SchedulerApi {
  list(query: TaskFilters & { page: number; pageSize: number }): Promise<Page<ScheduledTask>>;
  statistics(): Promise<TaskStatistics>;
  detail(id: string): Promise<ScheduledTask>;
  save(draft: TaskDraft, id?: string): Promise<ScheduledTask>;
  remove(id: string): Promise<void>;
  status(id: string, enabled: boolean): Promise<void>;
  run(id: string): Promise<TaskExecution>;
  duplicate(id: string): Promise<ScheduledTask>;
  executions(query: ExecutionFilters & { page: number; pageSize: number }): Promise<Page<TaskExecution>>;
  execution(id: string): Promise<TaskExecution>;
  templates(): Promise<TaskTemplate[]>;
  preview(schedule: TaskSchedule): Promise<SchedulePreview>;
  calendar(query: CalendarQuery): Promise<{ items: CalendarOccurrence[]; truncated: boolean }>;
  batch(ids: string[], action: 'enable' | 'pause' | 'delete'): Promise<void>;
  capabilities(): Promise<SchedulerCapabilities>;
}
