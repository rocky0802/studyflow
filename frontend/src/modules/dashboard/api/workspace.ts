import { apiRequest } from '@/shared/api/client';

export interface TodoInput {
  title: string; description: string; priority: 'LOW' | 'NORMAL' | 'HIGH';
  scheduledAt: string; dueAt: string | null; sourceType: string | null; sourceId: string | null;
}
export interface Todo extends TodoInput {
  id: string; status: 'OPEN' | 'IN_PROGRESS' | 'COMPLETED' | 'CANCELLED'; completedAt: string | null;
}
export interface Reminder { taskId: string; title: string; scheduledAt: string }
export interface Activity {
  type: string; title: string; summary: string; occurredAt: string; sourceId: string; path: string;
}
export interface Trend {
  days: { date: string; studySeconds: number; completedTasks: number; activities: number }[];
  totalSeconds: number;
}
export interface Overview {
  welcome: { nickname: string | null; avatarUrl: string | null; date: string; weekday: string; timezone: string; greeting: string };
  progress: { planned: number; completed: number; pending: number; percent: number | null; targetMinutes: number | null; studySeconds: number };
  statistics: {
    weekSeconds: number; previousWeekSeconds: number; changePercent: number | null; todaySeconds: number;
    monthSeconds: number; totalSeconds: number; totalCompleted: number;
    documents: { total: number; parsed: number; indexed: number; pending: number; failed: number };
    weekCompleted: number; weekPlanned: number; weekScheduledCompleted?: number; weekCompletionPercent: number | null;
    streak: number; longestStreak: number; lastLearningDate: string | null; studiedToday: boolean;
  };
  todos: Todo[]; trend: Trend; activities: Activity[];
}
export interface Suggestion {
  title: string; content: string; recommendedContent: string; recommendedMinutes: number;
  recommendedActions: string[]; sources: string[]; status: 'AI' | 'GENERIC' | 'RULE' | 'DISABLED'; generatedAt: string;
}
export interface Session { id: string; sequence: number; endedAt: string | null }

const root = '/workspace';
function setStatus(id: string, status: Todo['status']) {
  return apiRequest<Todo>(`${root}/todos/${id}/status`, {
    method: 'PATCH', body: JSON.stringify({ status })
  });
}
export const workspace = {
  overview: () => apiRequest<Overview>(`${root}/overview`),
  trend: (days: 7 | 30) => apiRequest<Trend>(`${root}/trends?days=${days}`),
  activities: (offset: number) => apiRequest<Activity[]>(`${root}/activities?limit=5&offset=${offset}`),
  advice: (refresh: boolean) => apiRequest<Suggestion>(`${root}/daily-suggestion${refresh ? '/regenerate' : ''}`, {
    method: refresh ? 'POST' : 'GET', signal: AbortSignal.timeout(45000)
  }),
  addAdviceTodo: (generatedAt: string, actionIndex: number) => apiRequest<{ todoId: string }>(`${root}/daily-suggestion/todos`, {
    method: 'POST', body: JSON.stringify({ generatedAt, actionIndex })
  }),
  todos: (date: string, overdue: boolean, offset: number) => apiRequest<Todo[]>(
    `${root}/todos?date=${encodeURIComponent(date)}&overdue=${overdue}&offset=${offset}&limit=20`),
  reminders: (date: string) => apiRequest<Reminder[]>(`${root}/reminders?date=${encodeURIComponent(date)}`),
  save: (id: string | undefined, todo: TodoInput) => apiRequest<Todo>(`${root}/todos${id ? '/' + id : ''}`, {
    method: id ? 'PUT' : 'POST', body: JSON.stringify(todo)
  }),
  setStatus,
  toggle: (todo: Todo) => setStatus(todo.id, todo.status === 'COMPLETED' ? 'OPEN' : 'COMPLETED'),
  remove: (id: string) => apiRequest<void>(`${root}/todos/${id}`, { method: 'DELETE' }),
  start: (token: string) => apiRequest<Session>(`${root}/sessions`, { method: 'POST' }, token),
  heartbeat: (session: Session, token: string, taskId?: string) => apiRequest<Session>(`${root}/sessions/${session.id}/heartbeat`, {
    method: 'POST', keepalive: true, body: JSON.stringify({ sequence: session.sequence + 1, active: true, taskId })
  }, token),
  finish: (id: string, token: string) => apiRequest<Session>(`${root}/sessions/${id}/finish`, { method: 'POST', keepalive: true }, token)
};
