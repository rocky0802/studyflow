import type { ScheduledTask, TaskExecution, TaskStatistics, TaskTemplate } from '../types/tasks';

const now = new Date();
const iso = (offset: number) => new Date(now.getTime() + offset * 86400000).toISOString();
const id = () => crypto.randomUUID();

export const taskTemplates: TaskTemplate[] = [
  { id: 'daily-plan', name: '每日学习计划', description: '每天生成一份可执行的学习安排', icon: 'book', category: '学习', defaultConfig: { type: 'ai', scheduleType: 'daily', runTime: '08:00', name: '每日学习计划', prompt: '请根据我的学习目标生成今天的学习计划。', description: '每天生成一份可执行的学习安排' } },
  { id: 'english-review', name: '每日英语单词复习', description: '按时提醒并生成单词复习内容', icon: 'brain', category: '学习', defaultConfig: { type: 'review', scheduleType: 'daily', runTime: '20:00', name: '每日英语单词复习', prompt: '生成今天的英语单词复习题。', description: '按时提醒并生成单词复习内容' } },
  { id: 'weekly-summary', name: '每周学习总结', description: '汇总一周学习记录并给出建议', icon: 'file', category: '总结', defaultConfig: { type: 'ai', scheduleType: 'weekly', weekdays: [7], runTime: '20:00', name: '每周学习总结', prompt: '请总结本周学习进展并给出下周建议。', description: '汇总一周学习记录并给出建议' } },
  { id: 'paper-reminder', name: '每日论文阅读提醒', description: '提醒你完成当天的论文阅读', icon: 'bell', category: '科研', defaultConfig: { type: 'reminder', scheduleType: 'daily', runTime: '21:00', name: '每日论文阅读提醒', content: '请完成今天的论文阅读。', description: '提醒你完成当天的论文阅读' } },
  { id: 'exam-countdown', name: '考试倒计时提醒', description: '定期提醒重要考试日期', icon: 'clock', category: '提醒', defaultConfig: { type: 'reminder', scheduleType: 'weekly', weekdays: [1], runTime: '09:00', name: '考试倒计时提醒', content: '距离考试还有一段时间，请合理安排复习。', description: '定期提醒重要考试日期' } },
  { id: 'knowledge-review', name: '知识库定期复习', description: '从知识库中生成复习任务', icon: 'book', category: '知识库', defaultConfig: { type: 'knowledge', scheduleType: 'weekly', weekdays: [6], runTime: '10:00', name: '知识库定期复习', description: '从知识库中生成复习任务' } },
  { id: 'ai-qa', name: '每日 AI 知识问答', description: '每天向 AI 提出一个知识问题', icon: 'brain', category: 'AI', defaultConfig: { type: 'ai', scheduleType: 'daily', runTime: '18:30', name: '每日 AI 知识问答', prompt: '请提出并回答一个与我的研究方向相关的高质量问题。', description: '每天向 AI 提出一个知识问题' } },
  { id: 'qq-reminder', name: 'QQ 定时消息提醒', description: '给指定 QQ Bot 接收对象发送消息', icon: 'message', category: '通知', defaultConfig: { type: 'qqbot', scheduleType: 'once', runTime: '09:00', name: 'QQ 定时消息提醒', content: '这是来自 StudyFlow 的定时提醒。', description: '给指定 QQ Bot 接收对象发送消息' } }
];

const seedTasks: ScheduledTask[] = [
  { id: 'task-plan', name: '每日学习计划', description: '根据今日目标生成学习安排并发送站内提醒', type: 'ai', enabled: true, scheduleType: 'daily', cronExpression: '', timezone: 'Asia/Shanghai', runTime: '08:00', modelName: 'DeepSeek Chat', prompt: '请根据我的学习目标生成今天的学习计划。', notificationChannels: ['in_app'], notificationCondition: 'always', timeoutSeconds: 120, retryCount: 1, retryIntervalMinutes: 10, allowConcurrent: false, missedRunPolicy: 'skip', nextRunAt: iso(1), lastRunAt: iso(-1), lastRunStatus: 'success', createdAt: iso(-18), updatedAt: iso(-1) },
  { id: 'task-paper', name: '论文阅读提醒', description: '提醒完成当天的论文阅读记录', type: 'reminder', enabled: true, scheduleType: 'daily', cronExpression: '', timezone: 'Asia/Shanghai', runTime: '21:00', content: '请完成今天的论文阅读记录。', notificationChannels: ['in_app'], notificationCondition: 'always', timeoutSeconds: 60, retryCount: 0, retryIntervalMinutes: 5, allowConcurrent: true, missedRunPolicy: 'skip', nextRunAt: iso(1), lastRunAt: iso(-1), lastRunStatus: 'success', createdAt: iso(-9), updatedAt: iso(-2) },
  { id: 'task-review', name: '英语单词复习', description: '生成今天的单词复习题并通知我', type: 'review', enabled: false, scheduleType: 'weekly', cronExpression: '', timezone: 'Asia/Shanghai', runTime: '20:00', weekdays: [1, 3, 5], notificationChannels: ['in_app'], notificationCondition: 'success', timeoutSeconds: 180, retryCount: 2, retryIntervalMinutes: 15, allowConcurrent: false, missedRunPolicy: 'catch_up', nextRunAt: iso(2), lastRunAt: iso(-2), lastRunStatus: 'failed', createdAt: iso(-30), updatedAt: iso(-2) },
  { id: 'task-summary', name: '每周学习总结', description: '汇总学习记录，输出本周总结与改进建议', type: 'ai', enabled: true, scheduleType: 'weekly', cronExpression: '', timezone: 'Asia/Shanghai', runTime: '20:00', weekdays: [7], modelName: 'GPT-4o mini', prompt: '总结本周学习进展并给出下周建议。', notificationChannels: ['in_app'], notificationCondition: 'success', timeoutSeconds: 180, retryCount: 1, retryIntervalMinutes: 10, allowConcurrent: false, missedRunPolicy: 'skip', nextRunAt: iso(4), lastRunAt: iso(-3), lastRunStatus: 'success', createdAt: iso(-44), updatedAt: iso(-3) }
];
const seedExecutions: TaskExecution[] = seedTasks.map((task, index) => ({ id: `exec-${index}`, taskId: task.id, taskName: task.name, taskType: task.type, status: task.lastRunStatus || 'success', triggerType: 'scheduled', startedAt: task.lastRunAt || iso(-1), finishedAt: task.lastRunAt || iso(-1), duration: 1200 + index * 480, output: task.lastRunStatus === 'failed' ? '' : '任务已完成，结果已发送到站内消息。', errorMessage: task.lastRunStatus === 'failed' ? '上游模型响应超时' : undefined, promptTokens: 840, completionTokens: 360, totalTokens: 1200, modelName: task.modelName, notificationResult: '站内消息已发送' }));

const key = 'studyflow.tasks.mock.v1';
function read<T>(suffix: string, fallback: T): T { try { const value = localStorage.getItem(`${key}.${suffix}`); return value ? JSON.parse(value) as T : fallback; } catch { return fallback; } }
function write<T>(suffix: string, value: T) { localStorage.setItem(`${key}.${suffix}`, JSON.stringify(value)); }
export function getTasks() { return read('tasks', seedTasks); }
export function setTasks(tasks: ScheduledTask[]) { write('tasks', tasks); }
export function getExecutions() { return read('executions', seedExecutions); }
export function setExecutions(items: TaskExecution[]) { write('executions', items); }
export function taskStatistics(tasks = getTasks()): TaskStatistics { return { all: tasks.length, enabled: tasks.filter(task => task.enabled).length, paused: tasks.filter(task => !task.enabled).length, failed: tasks.filter(task => task.lastRunStatus === 'failed').length }; }
