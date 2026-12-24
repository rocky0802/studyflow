import { computed, ref } from 'vue';
import { tasksApi } from '../api/tasks';
import type { ScheduledTask, TaskExecution, TaskQuery, TaskStatistics } from '../types/tasks';

export function useScheduledTasks() {
  const tasks = ref<ScheduledTask[]>([]);
  const executions = ref<TaskExecution[]>([]);
  const statistics = ref<TaskStatistics>({ all: 0, enabled: 0, paused: 0, failed: 0 });
  const loading = ref(false);
  const busy = ref(false);
  const error = ref('');
  const query = ref<TaskQuery>({ search: '', type: '', status: '', page: 1, pageSize: 8 });
  const total = ref(0);
  const totalPages = computed(() => Math.max(1, Math.ceil(total.value / (query.value.pageSize || 8))));
  async function refresh() { loading.value = true; error.value = ''; try { const [result, stats] = await Promise.all([tasksApi.list(query.value), tasksApi.statistics()]); tasks.value = result.items; total.value = result.total; statistics.value = stats; } catch (cause) { error.value = cause instanceof Error ? cause.message : '任务加载失败'; } finally { loading.value = false; } }
  async function refreshExecutions(filters: { search?: string; status?: string } = {}) { try { executions.value = await tasksApi.executions(filters); } catch (cause) { error.value = cause instanceof Error ? cause.message : '执行记录加载失败'; } }
  async function mutate(action: () => Promise<unknown>) { if (busy.value) return false; busy.value = true; error.value = ''; try { await action(); await refresh(); return true; } catch (cause) { error.value = cause instanceof Error ? cause.message : '操作失败，请重试'; return false; } finally { busy.value = false; } }
  return { tasks, executions, statistics, loading, busy, error, query: query.value, total, totalPages, refresh, refreshExecutions, mutate };
}
