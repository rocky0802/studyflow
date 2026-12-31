export type TaskType = 'reminder' | 'ai' | 'review' | 'knowledge' | 'qqbot' | 'custom' | 'weekly_report';
export type ScheduleType = 'once' | 'interval' | 'daily' | 'weekly' | 'monthly' | 'cron';
export type TaskStatus = 'enabled' | 'paused' | 'running' | 'completed' | 'expired';
export type ExecutionStatus = 'pending' | 'running' | 'success' | 'partial' | 'failed' | 'cancelled' | 'timeout' | 'skipped';
export type TriggerType = 'scheduled' | 'manual' | 'retry' | 'catch_up';
export const triggerLabels: Record<TriggerType, string> = { scheduled: '定时触发', manual: '手动触发', retry: '失败重试', catch_up: '错过补偿' };

export interface ScheduledTask {
  id: string;
  name: string;
  description: string;
  type: TaskType;
  enabled: boolean;
  scheduleType: ScheduleType;
  scheduleStatus?: 'ENABLED'|'PAUSED'|'COMPLETED'|'EXPIRED'|'FAILED'|'RUNNING'|'RETRYING';
  runCount?: number;
  cronExpression: string;
  timezone: string;
  startAt?: string;
  endAt?: string;
  expireAt?: string;
  maxRuns?: number;
  intervalValue?: number;
  intervalUnit?: 'minute' | 'hour' | 'day';
  weekdays?: number[];
  dayOfMonth?: number;
  runTime: string;
  modelConfigId?: string;
  knowledgeBaseId?: string;
  modelName?: string;
  prompt?: string;
  systemPrompt?: string;
  outputFormat?: 'text' | 'markdown' | 'json';
  maxOutputTokens?: number;
  temperature?: number;
  content?: string;
  notificationChannels: Array<'in_app' | 'qqbot' | 'email'>;
  notificationCondition: 'always' | 'success' | 'failure';
  timeoutSeconds: number;
  retryCount: number;
  retryIntervalMinutes: number;
  allowConcurrent: boolean;
  missedRunPolicy: 'skip' | 'catch_up';
  nextRunAt?: string;
  lastRunAt?: string;
  lastRunStatus?: ExecutionStatus;
  createdAt: string;
  updatedAt: string;
}

export interface TaskExecution {
  id: string;
  taskId: string;
  timezone?: string;
  userId?: string;
  taskName: string;
  taskType: TaskType;
  status: ExecutionStatus;
  triggerType: TriggerType;
  scheduledAt?: string | null;
  startedAt?: string | null;
  finishedAt?: string | null;
  createdAt?: string;
  traceId?: string;
  retryCount?: number;
  duration?: number;
  output?: string;
  errorMessage?: string;
  errorCode?: string;
  promptTokens?: number;
  completionTokens?: number;
  totalTokens?: number;
  modelName?: string;
  notificationResult?: string;
  logicalId?: string;
  notificationId?: string;
  notificationCreatedAt?: string;
  emailState?: string;
  emailSentAt?: string;
  qqState?: string;
  qqSentAt?: string;
}

export interface TaskTemplate {
  taskType?: TaskType;
  id: string;
  name: string;
  description: string;
  icon: 'book' | 'brain' | 'bell' | 'clock' | 'file' | 'message';
  category: string;
  defaultConfig: Partial<ScheduledTask>;
}

export interface TaskStatistics { all: number; enabled: number; paused: number; failed: number; }
export interface TaskQuery { search?: string; type?: TaskType | ''; status?: TaskStatus | 'failed' | ''; page?: number; pageSize?: number; }
export interface TaskListResult { items: ScheduledTask[]; total: number; }
export interface CalendarEntry { date: string; tasks: Array<ScheduledTask & { occurrenceAt: string }>; }

export const taskTypeLabels: Record<TaskType, string> = { reminder: '普通提醒', weekly_report: '学习周报', ai: 'AI 自动执行', review: '学习复习', knowledge: '知识库任务', qqbot: 'QQ Bot 消息', custom: '自定义任务' };
export const scheduleLabels: Record<ScheduleType, string> = { once: '仅执行一次', interval: '固定间隔', daily: '每天', weekly: '每周', monthly: '每月', cron: '自定义 Cron' };
export const executionLabels: Record<ExecutionStatus, string> = { pending: '等待执行', running: '执行中', success: '执行成功', partial: '部分成功', failed: '执行失败', cancelled: '已取消', timeout: '执行超时', skipped: '已跳过' };
