<script setup lang="ts">
import { formatBytes } from '@/modules/knowledge/types/knowledge.types';
import { onMounted, onUnmounted, ref } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import ProfileNotice from './ProfileNotice.vue';
import ProfileDialog from './ProfileDialog.vue';
import DeleteAccountDialog from './DeleteAccountDialog.vue';
import { useDataManagement } from '../composables/useDataManagement';
import type { ExportKind } from '../types/profile.types';

const emit = defineEmits<{ changed: [] }>();
const props = defineProps<{ initialExport?: 'notes' | 'conversations'; focusCleanup?: boolean }>();
const cleanupSection = ref<HTMLElement>();
const { counts, recordings, recordingError, recordingResult, loading, error, busy, job, jobError, cleanup, cleanupError, load, exportData, download, deleteData, clearRecordings } = useDataManagement(() => emit('changed'));
const exportOpen = ref(!!props.initialExport);
const deletionOpen = ref(false);
const selected = ref<ExportKind[]>(props.initialExport ? [props.initialExport] : []);
const kinds = [{ key: 'conversations', label: '历史对话', icon: 'message' }, { key: 'knowledge', label: '知识库', icon: 'book' }, { key: 'notes', label: '学习笔记', icon: 'note' }, { key: 'tasks', label: '定时任务', icon: 'clock' }] as const;
const stats = [...kinds, { key: 'knowledgeDocuments', label: '知识库文档', icon: 'file' }] as const;
async function submitExport() {
  if (selected.value.length && await exportData({ types: [...selected.value], format: 'json' })) exportOpen.value = false;
}
onMounted(() => {
  void load();
  window.addEventListener('focus', load);
  if (props.focusCleanup && !exportOpen.value) cleanupSection.value?.focus();
});
onUnmounted(() => window.removeEventListener('focus', load));
</script>

<template>
  <div class="pf-stack">
    <section class="pf-card">
      <header class="pf-section-header"><div><h3>你的学习数据</h3><p>服务器统计仅包含当前账号未删除的记录。</p></div><button class="pf-button" type="button" :disabled="loading" @click="load"><AppIcon name="refresh" :size="15" />刷新</button></header>
      <ProfileNotice :loading="loading" :error="error" @retry="load" />
      <div class="pf-data-grid">
        <article v-for="item in stats" :key="item.key"><AppIcon :name="item.icon" :size="18" /><strong>{{ counts?.[item.key]?.toLocaleString() ?? '—' }}</strong><span>{{ item.label }}</span></article>
        <article><AppIcon name="file" :size="18" /><strong>{{ counts ? formatBytes(counts.knowledgeStorageBytes) : '—' }}</strong><span>知识库资料大小</span><small>同一文件在不同库分别计入</small></article>
        <article><AppIcon name="mic" :size="18" /><strong>{{ counts?.recordings?.toLocaleString() ?? '—' }}</strong><span>云端录音</span><small>{{ recordingError || `本机：${recordings?.toLocaleString() ?? '—'} 个录音文件（可能含副本）` }}</small></article>
        <article><AppIcon name="scan" :size="18" /><strong>{{ counts?.ocr?.toLocaleString() ?? '—' }}</strong><span>知识库 OCR 文档</span><small>仅统计已导入知识库的识别记录</small></article>
      </div>
    </section>
    <section class="pf-card">
      <header class="pf-section-header"><div><h3>数据导出</h3><p>导出对话、知识库、笔记和定时任务的有限 JSON 副本，不含附件。</p></div><button class="pf-button" type="button" :disabled="busy" @click="exportOpen = true">创建导出</button></header>
      <div v-if="job" class="pf-export-status" role="status"><p>{{ job.message }}</p><button v-if="job.status === 'completed'" class="pf-button pf-primary" type="button" :disabled="busy" @click="download">下载 JSON</button></div>
      <p v-if="!exportOpen && jobError" class="pf-field-error" role="alert">{{ jobError }}</p>
    </section>
    <section ref="cleanupSection" class="pf-card" tabindex="-1" aria-label="历史数据清理">
      <header class="pf-section-header"><div><h3>历史数据清理</h3><p>清理对话和本机录音后不可恢复，请先备份需要保留的内容。</p></div></header>
      <div class="pf-setting-row"><div class="pf-setting-copy"><h4>AI 对话记录</h4><p>每次最多清理 100 条，保留独立笔记和可复用上传文件。</p></div><button class="pf-button pf-danger" type="button" :disabled="busy || loading" @click="deleteData">清理记录</button></div>
      <p v-if="cleanup" role="status">已删除 {{ cleanup.deleted }} 条，跳过生成中 {{ cleanup.skippedActive }} 条，失败 {{ cleanup.failed }} 条，剩余 {{ cleanup.remaining }} 条。</p>
      <div class="pf-setting-row"><div class="pf-setting-copy"><h4>本机录音</h4><p>仅清理此账号在当前浏览器已保存的录音，保留独立笔记。<RouterLink to="/recording">逐条管理录音</RouterLink></p></div><button class="pf-button pf-danger" type="button" :disabled="busy || loading || !recordings" @click="clearRecordings">清理录音</button></div>
      <p v-if="recordingResult" role="status">{{ recordingResult }}</p>
      <p v-if="cleanupError" class="pf-field-error" role="alert">{{ cleanupError }}</p>
      <div class="pf-setting-row"><div class="pf-setting-copy"><h4>学习笔记</h4><p>在笔记页导出单篇 Markdown，或进入回收站恢复、彻底删除笔记。</p></div><RouterLink class="pf-button" to="/notes">管理笔记</RouterLink></div>
      <div class="pf-setting-row"><div class="pf-setting-copy"><h4>OCR 文档</h4><p>已入库的识别结果属于知识库文档，请按需逐条管理。</p></div><RouterLink class="pf-button" to="/knowledge">前往知识库</RouterLink></div>
    </section>
    <section class="pf-card">
      <div class="pf-setting-row"><div class="pf-setting-copy"><h3>账号注销</h3><p>确认后账号立即停用，等待后续处理。学习数据和本机录音将保留。</p></div><button class="pf-button pf-danger" type="button" :disabled="busy" @click="deletionOpen = true">申请注销账号</button></div>
    </section>
    <DeleteAccountDialog v-if="deletionOpen" open @close="deletionOpen = false" />
    <ProfileDialog :open="exportOpen" title="导出个人数据" :busy="busy" @close="exportOpen = false">
      <p class="pf-dialog-description">每节最多 100 条及约 400 KB，部分正文最多 8,000 字符。截断范围详见 JSON 的 truncatedSections。你自行填写的内容仍可能含敏感信息，请妥善保管。</p>
      <form id="pf-export-form" class="pf-stacked-form" @submit.prevent="submitExport">
        <div class="pf-export-options"><label v-for="item in kinds" :key="item.key"><input v-model="selected" type="checkbox" :value="item.key" :disabled="busy" />{{ item.label }}</label></div>
        <p v-if="jobError" class="pf-field-error" role="alert">{{ jobError }}</p>
      </form>
      <template #footer><button class="pf-button" type="button" :disabled="busy" @click="exportOpen = false">取消</button><button class="pf-button pf-primary" type="submit" form="pf-export-form" :disabled="busy || !selected.length">{{ busy ? '创建中…' : '创建 JSON 导出' }}</button></template>
    </ProfileDialog>
  </div>
</template>
