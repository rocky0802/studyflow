import { apiRequest } from '@/shared/api/client';
import type { KnowledgeArtifact, KnowledgeBase, KnowledgeCreatePayload, KnowledgeDocument, KnowledgeStatistics } from '../types/knowledge.types';

export const knowledgeMockMode = import.meta.env.VITE_KNOWLEDGE_MOCK === 'true';

const mockBases: KnowledgeBase[] = [];
const mockDocuments: KnowledgeDocument[] = [];
const mockArtifacts: KnowledgeArtifact[] = [];
const wait = <T>(value: T) => new Promise<T>(resolve => window.setTimeout(() => resolve(structuredClone(value)), 220));

export const knowledgeApi = {
  async list(params: { keyword?: string; category?: string; sort?: string } = {}): Promise<KnowledgeBase[]> {
    if (knowledgeMockMode) {
      const keyword = params.keyword?.toLowerCase() || '';
      return wait(mockBases.filter(item => (!keyword || item.name.toLowerCase().includes(keyword) || item.tags.some(tag => tag.toLowerCase().includes(keyword))) && (!params.category || params.category === 'all' || item.category === params.category)));
    }
    const query = new URLSearchParams();
    if (params.keyword) query.set('keyword', params.keyword);
    if (params.category && params.category !== 'all') query.set('category', params.category);
    if (params.sort) query.set('sort', params.sort);
    return apiRequest<KnowledgeBase[]>(`/knowledge-bases${query.toString() ? `?${query}` : ''}`);
  },
  async statistics(): Promise<KnowledgeStatistics> {
    return knowledgeMockMode ? wait({ totalKnowledgeBases: mockBases.length, totalDocuments: mockDocuments.length, readyDocuments: mockDocuments.filter(item => item.status === 'READY').length, totalStorageBytes: mockBases.reduce((total, item) => total + item.totalSize, 0) }) : apiRequest<KnowledgeStatistics>('/knowledge-bases/statistics');
  },
  async get(id: string): Promise<KnowledgeBase> { return knowledgeMockMode ? wait(mockBases.find(item => item.id === id) || (() => { throw new Error('知识库不存在'); })()) : apiRequest<KnowledgeBase>(`/knowledge-bases/${id}`); },
  async create(payload: KnowledgeCreatePayload): Promise<KnowledgeBase> {
    if (!knowledgeMockMode) return apiRequest<KnowledgeBase>('/knowledge-bases', { method: 'POST', body: JSON.stringify(payload) });
    const now = new Date().toISOString(); const base: KnowledgeBase = { ...payload, id: `mock-${Date.now()}`, documentCount: 0, readyDocumentCount: 0, totalSize: 0, pinned: false, createdAt: now, updatedAt: now };
    mockBases.unshift(base); return wait(base);
  },
  async update(id: string, patch: Partial<KnowledgeCreatePayload> & { pinned?: boolean }): Promise<KnowledgeBase> { return knowledgeMockMode ? wait(Object.assign(mockBases.find(item => item.id === id) || {}, patch, { updatedAt: new Date().toISOString() }) as KnowledgeBase) : apiRequest<KnowledgeBase>(`/knowledge-bases/${id}`, { method: 'PATCH', body: JSON.stringify(patch) }); },
  async remove(id: string): Promise<void> { if (knowledgeMockMode) { const index = mockBases.findIndex(item => item.id === id); if (index >= 0) mockBases.splice(index, 1); return wait(undefined); } return apiRequest(`/knowledge-bases/${id}`, { method: 'DELETE' }); },
  async documents(id: string): Promise<KnowledgeDocument[]> { return knowledgeMockMode ? wait(mockDocuments.filter(item => item.knowledgeBaseId === id)) : apiRequest<KnowledgeDocument[]>(`/knowledge-bases/${id}/documents`); },
  async upload(id: string, file: File, onProgress?: (progress: number) => void): Promise<KnowledgeDocument> {
    if (knowledgeMockMode) { const now = new Date().toISOString(); const document: KnowledgeDocument = { id: `doc-${Date.now()}`, knowledgeBaseId: id, name: file.name, mimeType: file.type || 'text/plain', size: file.size, status: 'READY', progress: 100, createdAt: now, updatedAt: now }; mockDocuments.unshift(document); onProgress?.(100); return wait(document); }
    const body = new FormData(); body.append('file', file); return apiRequest<KnowledgeDocument>(`/knowledge-bases/${id}/documents`, { method: 'POST', body });
  },
  async removeDocument(id: string, documentId: string): Promise<void> { if (knowledgeMockMode) { const index = mockDocuments.findIndex(item => item.id === documentId); if (index >= 0) mockDocuments.splice(index, 1); return wait(undefined); } return apiRequest(`/knowledge-bases/${id}/documents/${documentId}`, { method: 'DELETE' }); },
  async reprocess(id: string, documentId: string): Promise<void> { return knowledgeMockMode ? wait(undefined) : apiRequest(`/knowledge-bases/${id}/documents/${documentId}/reprocess`, { method: 'POST' }); },
  async artifacts(id: string): Promise<KnowledgeArtifact[]> { return knowledgeMockMode ? wait(mockArtifacts.filter(item => item.knowledgeBaseId === id)) : apiRequest<KnowledgeArtifact[]>(`/knowledge-bases/${id}/artifacts`); },
  async createArtifact(id: string, type: KnowledgeArtifact['type']): Promise<KnowledgeArtifact> { return knowledgeMockMode ? wait({ id: `artifact-${Date.now()}`, knowledgeBaseId: id, type, name: type === 'summary' ? '知识点总结' : '学习成果', status: 'PROCESSING', createdAt: new Date().toISOString() }) : apiRequest<KnowledgeArtifact>(`/knowledge-bases/${id}/artifacts`, { method: 'POST', body: JSON.stringify({ type }) }); }
};
