export type DocumentStatus = 'PENDING' | 'UPLOADING' | 'PARSING' | 'CHUNKING' | 'EMBEDDING' | 'READY' | 'FAILED' | 'CANCELLED';
export type KnowledgeViewMode = 'grid' | 'list';

export interface KnowledgeBase {
  id: string;
  name: string;
  description: string;
  category: string;
  tags: string[];
  icon: string;
  documentCount: number;
  readyDocumentCount: number;
  totalSize: number;
  embeddingModelId?: string;
  rerankModelId?: string;
  chatModelId?: string;
  pinned: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface KnowledgeDocument {
  id: string;
  knowledgeBaseId: string;
  name: string;
  mimeType: string;
  size: number;
  pageCount?: number;
  chunkCount?: number;
  status: DocumentStatus;
  progress?: number;
  errorMessage?: string;
  createdAt: string;
  updatedAt: string;
}

export interface KnowledgeCitation {
  id: string;
  documentId: string;
  documentName: string;
  pageNumber?: number;
  section?: string;
  content: string;
  score?: number;
}

export interface KnowledgeStatistics {
  totalKnowledgeBases: number;
  totalDocuments: number;
  readyDocuments: number;
  totalStorageBytes: number;
}

export interface KnowledgeArtifact {
  id: string;
  knowledgeBaseId: string;
  type: 'summary' | 'quiz' | 'mindmap' | 'flashcard' | 'plan';
  name: string;
  status: 'READY' | 'PROCESSING' | 'FAILED';
  createdAt: string;
}

export interface KnowledgeCreatePayload {
  name: string;
  description: string;
  category: string;
  tags: string[];
  icon: string;
  embeddingModelId?: string;
  rerankModelId?: string;
  chatModelId?: string;
}
