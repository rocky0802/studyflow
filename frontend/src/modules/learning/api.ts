import { apiRequest } from '@/shared/api/client';
import type { Todo } from '@/modules/dashboard/api/workspace';

export type Origin = 'MANUAL' | 'AI' | 'AUTO';
export type Kind = 'BASE' | 'DOCUMENT' | 'NOTE';
export type Resource = { kind: Kind; id: string };
export type ResourceOption = Resource & { label: string; baseId: string | null };
export type TaskInput = {
  title: string; description: string; courseName: string; objective: string; date: string;
  deadline: string | null; estimatedMinutes: number; priority: Todo['priority']; resources: Resource[]; remindAt: string | null;
};
export type Feedback = { mastery: number; difficulty: number; actualMinutes: number | null; gaps: string; notes: string };
export type Task = {
  todo: Todo; planId: string | null; origin: Origin; courseName: string; objective: string; date: string;
  estimatedMinutes: number; actualMinutes: number; startedAt: string | null; overdue: boolean; remindAt: string | null;
  feedback: Feedback | null; resources: ResourceOption[];
};
export type Statistics = {
  date: string; timezone: string; todayTotal: number; todayCompleted: number; todayPending: number;
  todayInProgress: number; todayCompletionRate: number; totalCompleted: number; todayStudyMinutes: number; dailyTargetMinutes: number;
};
export type PlanInput = { title: string; description: string; objective: string; startDate: string; endDate: string; dailyMinutes: number };
export type Plan = { id: string; info: PlanInput; origin: Origin; status: 'ACTIVE' | 'ARCHIVED'; modelId: string | null; createdAt: string };
export type Draft = { info: PlanInput; tasks: TaskInput[] };
export type GenerationInput = {
  goal: string; direction: string; level: string; days: number; dailyMinutes: number; deadline: string | null;
  modelId: string | null; resources: Resource[]; useHistory: boolean; useProfile: boolean; adjustPlanId: string | null;
};
export type Generation = { id: string; origin: Origin; status: 'RUNNING' | 'READY' | 'FAILED' | 'CANCELLED' | 'CONFIRMED'; modelId: string | null; createdAt: string; draft: Draft | null };
export type Routine = { frequency: 'OFF' | 'DAILY' | 'WEEKLY'; time: string; dailyDigest: boolean; input: GenerationInput | null };
export type Action = 'start' | 'pause' | 'complete' | 'reopen' | 'cancel';
type Page<T> = { items: T[]; total: number };

function get<T>(path: string, params?: Record<string, string | number>) {
  const query = new URLSearchParams();
  for (const [key, value] of Object.entries(params ?? {})) if (value !== '') query.set(key, String(value));
  return apiRequest<T>(`/learning${path}${query.size ? `?${query}` : ''}`);
}
function write<T>(path: string, method: string, data?: unknown, signal?: AbortSignal) {
  return apiRequest<T>(`/learning${path}`, { method, body: data === undefined ? undefined : JSON.stringify(data), signal });
}
const id = encodeURIComponent;
export const learning = {
  stats: () => get<Statistics>('/tasks/statistics'),
  calendar: (from: string) => get<Record<string, number>>('/tasks/calendar', { from }),
  tasks: (params: Record<string, string | number>, today = false) => get<Page<Task>>(today ? '/tasks/today' : '/tasks', params),
  task: (key: string) => get<Task>(`/tasks/${id(key)}`),
  saveTask: (value: TaskInput, key?: string, planId?: string) => write<Task>(key ? `/tasks/${id(key)}` : planId ? `/plans/${id(planId)}/tasks` : '/tasks', key ? 'PUT' : 'POST', value),
  removeTask: (key: string) => write<void>(`/tasks/${id(key)}`, 'DELETE'),
  transition: (key: string, action: Action) => write<Task>(`/tasks/${id(key)}/${action}`, 'POST'),
  feedback: (key: string, value: Feedback) => write<Task>(`/tasks/${id(key)}/feedback`, 'PUT', value),
  resources: (kind: Kind, keyword: string) => get<ResourceOption[]>('/resources', { kind, keyword }),
  plans: (offset = 0) => get<Page<Plan>>('/plans', { offset }),
  savePlan: (value: PlanInput, key?: string) => write<Plan>(key ? `/plans/${id(key)}` : '/plans', key ? 'PUT' : 'POST', value),
  archive: (key: string) => write<void>(`/plans/${id(key)}`, 'DELETE'),
  generate: (requestId: string, input: GenerationInput, signal: AbortSignal) => write<Generation>('/plans/generate', 'POST', { requestId, input }, signal),
  generations: () => get<Generation[]>('/plans/generations'),
  generation: (key: string) => get<Generation>(`/plans/generations/${id(key)}`),
  cancel: (key: string) => write<void>(`/plans/generations/${id(key)}`, 'DELETE'),
  confirm: (draftId: string, draft: Draft) => write<Plan>('/plans/confirm', 'POST', { draftId, draft }),
  routine: () => get<Routine>('/routine'),
  saveRoutine: (value: Routine) => write<Routine>('/routine', 'PUT', value)
};
