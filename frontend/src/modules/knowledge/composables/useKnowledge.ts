import { computed, ref } from 'vue';
import { knowledgeApi } from '../api/knowledge.api';
import type { KnowledgeBase, KnowledgeCreatePayload, KnowledgeDocument, KnowledgeStatistics } from '../types/knowledge.types';

export function useKnowledge() {
  const bases = ref<KnowledgeBase[]>([]); const documents = ref<KnowledgeDocument[]>([]); const statistics = ref<KnowledgeStatistics>({ totalKnowledgeBases: 0, totalDocuments: 0, readyDocuments: 0, totalStorageBytes: 0 });
  const loading = ref(false); const error = ref('');
  const categories = computed(() => [...new Set(bases.value.map(item => item.category).filter(Boolean))]);
  async function refresh(params: { keyword?: string; category?: string; sort?: string } = {}) { loading.value = true; error.value = ''; try { const [nextBases, nextStatistics] = await Promise.all([knowledgeApi.list(params), knowledgeApi.statistics()]); bases.value = nextBases; statistics.value = nextStatistics; } catch (cause) { error.value = cause instanceof Error ? cause.message : '知识库加载失败'; } finally { loading.value = false; } }
  async function loadDocuments(id: string) { documents.value = await knowledgeApi.documents(id); }
  async function create(payload: KnowledgeCreatePayload) { await knowledgeApi.create(payload); await refresh(); }
  async function update(id: string, patch: Partial<KnowledgeCreatePayload> & { pinned?: boolean }) { await knowledgeApi.update(id, patch); await refresh(); }
  async function remove(id: string) { await knowledgeApi.remove(id); await refresh(); }
  async function upload(id: string, file: File, onProgress?: (progress: number) => void) { const document = await knowledgeApi.upload(id, file, onProgress); documents.value.unshift(document); return document; }
  return { bases, documents, statistics, categories, loading, error, refresh, loadDocuments, create, update, remove, upload };
}
