import { computed, onBeforeUnmount, ref } from 'vue';
import { profileApi, profileDemoMode, requireProfileBackend } from '../api/profile.api';
import type { DataCounts, DataKind, ExportJob, ExportRequest } from '../types/profile.types';
import { errorText, useProfileUi } from './useProfileUi';
export function useDataManagement() {
  const ui = useProfileUi(); const counts = ref<DataCounts | null>(null); const loading = ref(false); const error = ref(''); const busy = ref(false); const job = ref<ExportJob | null>(null); const jobError = ref('');
  let disposed = false; let timer: ReturnType<typeof setTimeout> | undefined;
  const downloadUrl = computed(() => {
    if (job.value?.status !== 'completed' || !job.value.downloadUrl) return '';
    try { const url = new URL(job.value.downloadUrl, location.origin); return url.origin === location.origin && ['http:', 'https:'].includes(url.protocol) ? url.href : ''; } catch { return ''; }
  });
  async function load() { loading.value = true; error.value = ''; try { if (!profileDemoMode) counts.value = await profileApi.dataCounts(); } catch (e) { error.value = errorText(e); } finally { loading.value = false; } }
  async function checkExport() {
    clearTimeout(timer); if (!job.value || disposed) return; jobError.value = '';
    try { const result = await profileApi.exportStatus(job.value.id); if (!disposed) { job.value = result; if (result.status === 'pending' || result.status === 'processing') timer = setTimeout(() => { void checkExport(); }, 3000); } }
    catch (e) { if (!disposed) jobError.value = errorText(e); }
  }
  async function exportData(request: ExportRequest) {
    if (busy.value) return false; busy.value = true; jobError.value = ''; clearTimeout(timer);
    try { requireProfileBackend(); job.value = await profileApi.exportData(request); if (job.value.status === 'pending' || job.value.status === 'processing') timer = setTimeout(() => { void checkExport(); }, 3000); return true; }
    catch (e) { jobError.value = errorText(e); return false; } finally { busy.value = false; }
  }
  async function deleteData(type: DataKind, label: string) {
    if (busy.value || !await ui.confirm({ title: `清理${label}？`, message: `将永久删除当前账户的全部${label}，无法恢复。已独立保存的学习笔记应保留；关联来源链接将不可用。请先导出需要保留的数据。此范围必须由后端再次验证并执行。`, confirmText: '确认永久删除', danger: true })) return;
    busy.value = true; error.value = '';
    try { requireProfileBackend(); await profileApi.deleteData(type); await load(); ui.notify(`${label}已由服务器清理`); } catch (e) { error.value = errorText(e); } finally { busy.value = false; }
  }
  onBeforeUnmount(() => { disposed = true; clearTimeout(timer); });
  return { counts, loading, error, busy, job, jobError, downloadUrl, load, exportData, checkExport, deleteData };
}
