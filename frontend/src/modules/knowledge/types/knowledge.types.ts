export const labels = { QUEUED:'等待处理', PARSING:'解析中', PARSED:'已解析，未索引', CHUNKING:'分块中', EMBEDDING:'向量化中', INDEXING:'写入索引', READY:'可检索', FAILED:'处理失败', CANCELLED:'已取消' };
export type DocumentStatus = keyof typeof labels;
export type Page<T> = {items:T[]; total:number; page:number; pageSize:number};
export interface KnowledgeSelection {baseIds:string[];documentIds?:string[];allowGeneral:boolean}
export interface KnowledgeMessage {knowledge?:KnowledgeSelection;citations?:KnowledgeCitation[]}
export interface Chunk {id:string;chunkIndex:number;pageNumber?:number;section?:string;content:string;tokenEstimate?:number;tokenCount?:number;contentHash?:string}
export interface RetrievalResult {citations:KnowledgeCitation[];latencyMs:number;strategies:Record<string,string>}
export const categories = ['专业学习','课程资料','科研论文','考试复习','编程开发','项目实践','个人知识','其他'];
export const formatBytes = (n:number) => n<1024?`${n} B`:n<1048576?`${(n/1024).toFixed(1)} KB`:`${(n/1048576).toFixed(1)} MB`;
import { formatBusinessTime } from '../../../shared/utils/businessTime';
export const formatDate = (s:string) => formatBusinessTime(s, 'short');
export type KnowledgeViewMode = 'grid' | 'list';

export interface KnowledgeBase extends KnowledgeCreatePayload {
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
  sourceType:string;sourceId?:string;attachmentId:string;fileType:string;parsed:boolean;notice?:string;dimension?:number;indexVersion:string;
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

export interface KnowledgeCitation extends Chunk {
  knowledgeBaseId:string;originalRank:number;rerankScore?:number;rankScore?:number;
  id: string;
  documentId: string;
  documentName: string;
  pageNumber?: number;
  section?: string;
  content: string;
  score?: number;
}

export interface KnowledgeStatistics {
  parsedDocuments:number;
  totalKnowledgeBases: number;
  totalDocuments: number;
  readyDocuments: number;
  totalStorageBytes: number;
}

export interface KnowledgeCreatePayload {
  topK:number;similarityThreshold:number|null;strategy:string;splitStrategy:string;chunkSize:number;chunkOverlap:number;
  name: string;
  description: string;
  category: string;
  tags: string[];
  icon: string;
  embeddingModelId?: string;
  rerankModelId?: string;
  chatModelId?: string;
}
