import { onBeforeUnmount, ref } from 'vue';
import { storageKeys } from '@/shared/constants/storageKeys';
import { useUserStore } from '@/modules/auth/stores/user.store';
import { savedAudioIds } from '@/modules/recording/services/audio-storage.service';
import { readRecordingIndex, useRecordingStore } from '@/modules/recording/stores/recording.store';
import { profileApi, requireProfileBackend } from '../api/profile.api';
import type { DataCounts, DeleteResult, ExportJob, ExportRequest } from '../types/profile.types';
import { errorText, useProfileUi } from './useProfileUi';

export function useDataManagement(changed: () => void) {
  const ui = useProfileUi();
  const user = useUserStore();
  const counts = ref<DataCounts | null>(null);
  const recordings = ref<number | null>(null);
  const recordingError = ref('');
  const recordingResult = ref('');
  const recordingStore = useRecordingStore();
  let saved = new Set<string>();
  const loading = ref(false);
  const error = ref('');
  const busy = ref(false);
  const job = ref<ExportJob | null>(null);
  const jobError = ref('');
  const cleanup = ref<DeleteResult>();
  const cleanupError = ref('');
  let disposed = false;
  const token = localStorage.getItem(storageKeys.accessToken);
  const userId = user.profile.id || sessionStorage.getItem('studyflow.user.id');
  const current = () => !disposed && !!token && token === localStorage.getItem(storageKeys.accessToken)
    && (!userId || userId === (user.profile.id || sessionStorage.getItem('studyflow.user.id')));

  async function loadRecordings() {
    const id = user.profile.id || sessionStorage.getItem('studyflow.user.id');
    if (!id) throw new Error('账户身份尚未加载，请刷新统计。');
    const ids = await savedAudioIds(readRecordingIndex(id).map(row => row.id));
    if (current()) {
      saved = ids;
      recordings.value = ids.size;
    }
  }

  async function load() {
    if (loading.value || !current()) return;
    loading.value = true;
    counts.value = recordings.value = null;
    error.value = recordingError.value = '';
    try {
      requireProfileBackend();
      await Promise.all([
        profileApi.dataCounts().then(value => { if (current()) counts.value = value; })
          .catch(e => { if (current()) error.value = errorText(e); }),
        loadRecordings().catch(() => { if (current()) recordingError.value = '本机录音统计读取失败'; })
      ]);
    } catch (e) { error.value = errorText(e); }
    finally { loading.value = false; }
  }

  async function exportData(request: ExportRequest) {
    if (busy.value) return false;
    busy.value = true;
    jobError.value = '';
    try {
      requireProfileBackend();
      if (!current()) throw new Error('登录状态已变更，请重新打开数据管理。');
      const result = await profileApi.exportData(request);
      if (!current()) return false;
      job.value = result;
      return true;
    } catch (e) { if (!disposed) jobError.value = errorText(e); return false; }
    finally { busy.value = false; }
  }

  async function download() {
    if (!current() || busy.value || job.value?.status !== 'completed') return;
    busy.value = true;
    jobError.value = '';
    try {
      const blob = await profileApi.downloadExport(job.value.id);
      if (!current()) return;
      const url = URL.createObjectURL(blob);
      const link = document.createElement('a');
      link.href = url;
      link.download = 'studyflow-personal-data.json';
      link.click();
      window.setTimeout(() => URL.revokeObjectURL(url), 1000);
    } catch (e) { if (current()) jobError.value = errorText(e); }
    finally { busy.value = false; }
  }

  async function deleteData() {
    if (busy.value || !current()) return;
    busy.value = true;
    cleanupError.value = '';
    try {
      requireProfileBackend();
      if (!await ui.confirm({ title: '清理 AI 对话记录？', message: '将永久删除此账号的历史对话。独立笔记保留，对话来源链接将不可用。建议先导出所需数据。', confirmText: '继续', danger: true })) return;
      if (!current() || !await ui.confirm({ title: '再次确认永久清理', message: '每次最多处理 100 条，正在生成的对话会跳过。是否开始？', confirmText: '永久清理', danger: true })) return;
      if (!current()) return;
      const result = await profileApi.deleteConversations();
      if (!current()) return;
      cleanup.value = result;
      changed();
      await load();
    } catch (e) { if (current()) cleanupError.value = errorText(e); }
    finally { busy.value = false; }
  }

  async function clearRecordings() {
    if (busy.value || loading.value || !current() || !userId || !recordings.value) return;
    const snapshot = saved;
    busy.value = true;
    recordingResult.value = cleanupError.value = '';
    try {
      if (!await ui.confirm({ title: '清理本机录音？', message: `将删除此账号在当前浏览器已保存的 ${snapshot.size} 份音频及对应录音记录。请先下载重要录音，JSON 导出不含音频。`, confirmText: '继续', danger: true })) return;
      if (!current() || !await ui.confirm({ title: '再次确认删除录音', message: '此操作不可恢复，不会删除独立笔记或其他设备上的录音。', confirmText: '永久删除录音', danger: true })) return;
      if (!current()) return;
      const count = await recordingStore.clearSaved(userId, snapshot);
      if (current()) recordingResult.value = `已删除 ${count} 份本机录音。`;
    } catch (e) { if (current()) cleanupError.value = errorText(e); }
    finally {
      busy.value = false;
      if (current()) await load();
    }
  }

  onBeforeUnmount(() => { disposed = true; });
  return { counts, recordings, recordingError, recordingResult, loading, error, busy, job, jobError, cleanup, cleanupError, load, exportData, download, deleteData, clearRecordings };
}
