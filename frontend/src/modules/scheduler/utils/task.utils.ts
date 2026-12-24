import type { ExecutionStatus, TaskDraft, TaskStatus, TaskType, ScheduledTask } from '../types/scheduler.types';
export const taskTypes = {
  reminder: { label: '普通提醒', icon: 'bell', description: '把重要的事，交给一个准时的提醒。' },
  ai: { label: 'AI 自动执行', icon: 'zap', description: '定时运行 Prompt，整理你的学习成果。' },
  review: { label: '学习复习', icon: 'book', description: '循序渐进，让知识真正留下来。' },
  knowledge: { label: '知识库任务', icon: 'database', description: '连接资料与周期性的知识回顾。' },
  bot: { label: 'QQ Bot 消息', icon: 'bot', description: '通过机器人送达你的定时消息。' },
  custom: { label: '自定义任务', icon: 'wrench', description: '为特别的学习安排编写执行指令。' }
} as const;
export const taskStatuses: Record<TaskStatus, string> = { enabled: '已启用', paused: '已暂停', running: '执行中', completed: '已完成', expired: '已过期' };
export const executionStatuses: Record<ExecutionStatus, string> = { pending: '等待执行', running: '执行中', success: '执行成功', failed: '执行失败', cancelled: '已取消', timeout: '执行超时' };
export const channelLabels = { inApp: '站内消息', qqBot: 'QQ Bot', email: '邮件通知' };
export const triggerLabels = { scheduled: '定时触发', manual: '手动触发', retry: '失败重试' };
export const scheduleLabels = { once: '仅执行一次', interval: '固定间隔', daily: '每天', weekly: '每周', monthly: '每月', cron: '自定义 Cron' };
export function localDate(date = new Date()): string { return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`; }
export function createTaskDraft(): TaskDraft {
  const date = new Date(); date.setMinutes(date.getMinutes() + 30);
  return { name: '', description: '', type: 'reminder', enabled: true, reminderTitle: '', reminderContent: '', modelConfigId: '', prompt: '', systemPrompt: '', maxTokens: 2048, temperature: 0.7, outputFormat: 'markdown', reviewTopic: '', learningContent: '', reviewGoal: '', questionCount: 5, reviewMethod: 'questions', knowledgeId: '', documentId: '', instruction: '', outputRequirements: '', botId: '', recipient: '', message: '', scheduleType: 'daily', cronExpression: '0 0 8 * * *', timezone: Intl.DateTimeFormat().resolvedOptions().timeZone || 'Asia/Shanghai', onceAt: `${localDate(date)}T${String(date.getHours()).padStart(2, '0')}:${String(date.getMinutes()).padStart(2, '0')}`, time: '08:00', weekdays: [1, 2, 3, 4, 5], monthDay: 1, interval: 1, intervalUnit: 'hours', startDate: localDate(), endDate: '', expiresAt: '', maxRuns: null, notificationChannels: ['inApp'], notificationCondition: 'always', timeoutSeconds: 120, retryCount: 0, retryIntervalSeconds: 60, allowConcurrent: false, misfirePolicy: 'skip' };
}
export function scheduleDescription(task: TaskDraft): string {
  const unit = { minutes: '分钟', hours: '小时', days: '天' };
  switch (task.scheduleType) {
    case 'once': return `单次 · ${task.onceAt.replace('T', ' ')}`;
    case 'interval': return `每 ${task.interval} ${unit[task.intervalUnit]}`;
    case 'daily': return `每天 ${task.time}`;
    case 'weekly': return `每周 ${task.weekdays.map(d => '日一二三四五六'[d]).join('、')} · ${task.time}`;
    case 'monthly': return `每月 ${task.monthDay} 日 · ${task.time}`;
    case 'cron': return task.cronExpression;
  }
}
export function formatTaskTime(value?: string | null, timezone?: string): string {
  if (!value) return '—';
  const date = new Date(value); if (Number.isNaN(date.getTime())) return '时间无效';
  return new Intl.DateTimeFormat('zh-CN', { timeZone: timezone, month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', hourCycle: 'h23' }).format(date);
}
export function executionDuration(value: number | null) { return value == null ? '—' : value < 1000 ? `${value} ms` : `${(value / 1000).toFixed(1)} s`; }
export function unavailableTaskReason(type: TaskType) { return type === 'knowledge' ? '知识库与文档接口尚未接入' : type === 'bot' ? 'QQ Bot 与接收对象接口尚未接入' : type === 'custom' ? '自定义执行器尚未接入' : ''; }
export function taskCanToggle(task: ScheduledTask) { return !['running', 'completed', 'expired'].includes(task.status); }
