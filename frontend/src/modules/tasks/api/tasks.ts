import { apiRequest } from '@/shared/api/client';
import { getExecutions, getTasks, setExecutions, setTasks, taskStatistics, taskTemplates } from '../mocks/tasks';
import type { CalendarEntry, ScheduledTask, TaskExecution, TaskListResult, TaskQuery, TaskStatistics, TaskTemplate } from '../types/tasks';

const useMock = import.meta.env.VITE_TASKS_MODE === 'mock';
const request = <T>(path: string, method = 'GET', body?: unknown) => apiRequest<T>(`/tasks${path}`, { method, ...(body === undefined ? {} : { body: JSON.stringify(body) }) });
const copy = <T>(value: T): T => structuredClone(value);
function mockList(query: TaskQuery): TaskListResult { const all = getTasks(); const filtered = all.filter(task => (!query.search || `${task.name} ${task.description}`.toLowerCase().includes(query.search.toLowerCase())) && (!query.type || task.type === query.type) && (!query.status || (query.status === 'enabled' ? task.enabled : query.status === 'paused' ? !task.enabled : query.status === 'failed' ? task.lastRunStatus === 'failed' : true))); const page = query.page || 1; const pageSize = query.pageSize || 10; return { items: copy(filtered.slice((page - 1) * pageSize, page * pageSize)), total: filtered.length }; }
export const tasksApi = {
  list: (query: TaskQuery = {}) => useMock ? Promise.resolve(mockList(query)) : request<TaskListResult>(`?${new URLSearchParams(query as Record<string, string>).toString()}`),
  statistics: () => useMock ? Promise.resolve(copy(taskStatistics())) : request<TaskStatistics>('/statistics'),
  get: (id: string) => useMock ? Promise.resolve(copy(getTasks().find(task => task.id === id)!)) : request<ScheduledTask>(`/${id}`),
  save: async (task: Partial<ScheduledTask>) => { if (!useMock) return request<ScheduledTask>(task.id ? `/${task.id}` : '', task.id ? 'PUT' : 'POST', task); const all = getTasks(); const saved = { ...defaultTask(), ...task, id: task.id || crypto.randomUUID(), createdAt: task.createdAt || new Date().toISOString(), updatedAt: new Date().toISOString() } as ScheduledTask; const next = task.id ? all.map(item => item.id === task.id ? saved : item) : [saved, ...all]; setTasks(next); return copy(saved); },
  remove: async (id: string) => { if (!useMock) return request<void>(`/${id}`, 'DELETE'); setTasks(getTasks().filter(task => task.id !== id)); },
  setStatus: async (id: string, enabled: boolean) => { if (!useMock) return request<ScheduledTask>(`/${id}/status`, 'PATCH', { enabled }); const task = getTasks().find(item => item.id === id); if (!task) throw new Error('任务不存在'); task.enabled = enabled; task.updatedAt = new Date().toISOString(); setTasks(getTasks()); return copy(task); },
  run: async (id: string) => { if (!useMock) return request<TaskExecution>(`/${id}/run`, 'POST'); const task = getTasks().find(item => item.id === id); if (!task) throw new Error('任务不存在'); const execution: TaskExecution = { id: crypto.randomUUID(), taskId: id, taskName: task.name, taskType: task.type, status: 'success', triggerType: 'manual', startedAt: new Date().toISOString(), finishedAt: new Date().toISOString(), duration: 860, output: '模拟执行完成。正式执行由后端调度服务负责。', totalTokens: task.type === 'ai' ? 820 : undefined, modelName: task.modelName, notificationResult: '演示模式未发送外部通知' }; setExecutions([execution, ...getExecutions()]); task.lastRunAt = execution.startedAt; task.lastRunStatus = 'success'; setTasks(getTasks()); return copy(execution); },
  duplicate: async (id: string) => { const task = await tasksApi.get(id); return tasksApi.save({ ...task, id: undefined, name: `${task.name}（副本）`, enabled: false }); },
  executions: (query: { search?: string; status?: string } = {}) => useMock ? Promise.resolve(copy(getExecutions().filter(item => (!query.search || item.taskName.toLowerCase().includes(query.search.toLowerCase())) && (!query.status || item.status === query.status)))) : request<TaskExecution[]>(`/executions?${new URLSearchParams(query).toString()}`),
  execution: (id: string) => useMock ? Promise.resolve(copy(getExecutions().find(item => item.id === id)!)) : request<TaskExecution>(`/executions/${id}`),
  templates: () => useMock ? Promise.resolve(copy(taskTemplates)) : request<TaskTemplate[]>('/templates'),
  preview: (payload: Partial<ScheduledTask>) => useMock ? Promise.resolve(previewSchedule(payload)) : request<string[]>('/schedule/preview', 'POST', payload),
  calendar: async (from: string, to: string) => {
    if (useMock) return calendarEntries(from, to);
    const events = await request<Array<{ date: string; occurrenceAt: string; task: ScheduledTask }>>(`/calendar?from=${encodeURIComponent(from)}&to=${encodeURIComponent(to)}`);
    const grouped = new Map<string, CalendarEntry>();
    for (const event of events) {
      const entry = grouped.get(event.date) || { date: event.date, tasks: [] };
      entry.tasks.push({ ...event.task, occurrenceAt: event.occurrenceAt });
      grouped.set(event.date, entry);
    }
    return [...grouped.values()];
  },
  batch: async (ids: string[], action: 'enable' | 'pause' | 'delete') => { if (!useMock) return request<void>('/batch', 'POST', { ids, action }); for (const id of ids) { if (action === 'delete') await tasksApi.remove(id); else await tasksApi.setStatus(id, action === 'enable'); } }
};
function defaultTask(): ScheduledTask { return { id: '', name: '', description: '', type: 'reminder', enabled: true, scheduleType: 'daily', cronExpression: '', timezone: 'Asia/Shanghai', runTime: '09:00', notificationChannels: ['in_app'], notificationCondition: 'always', timeoutSeconds: 120, retryCount: 0, retryIntervalMinutes: 10, allowConcurrent: false, missedRunPolicy: 'skip', createdAt: '', updatedAt: '' }; }
function previewSchedule(task: Partial<ScheduledTask>): string[] { const base = new Date(); return Array.from({ length: 5 }, (_, i) => { const date = new Date(base); date.setDate(base.getDate() + i + 1); const [hour, minute] = (task.runTime || '09:00').split(':').map(Number); date.setHours(hour, minute, 0, 0); return date.toISOString(); }); }
function calendarEntries(from: string, to: string): CalendarEntry[] { const start = new Date(from).getTime(); const end = new Date(to).getTime(); const entries: CalendarEntry[] = []; for (const task of getTasks()) { if (!task.enabled || !task.nextRunAt) continue; const time = new Date(task.nextRunAt).getTime(); if (time >= start && time <= end) { const date = task.nextRunAt.slice(0, 10); const current = entries.find(item => item.date === date); const occurrence = { ...task, occurrenceAt: task.nextRunAt }; if (current) current.tasks.push(occurrence); else entries.push({ date, tasks: [occurrence] }); } } return entries; }
