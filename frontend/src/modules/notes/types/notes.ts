export const noteSources = {
  MANUAL: '手动记录', AI_CHAT: 'AI 智能对话', RECORDING: '智能录音', OCR: 'OCR 识别',
  KNOWLEDGE_BASE: '个人知识库', IMPORT: '文件导入', QQ_BOT: 'QQ Bot'
} as const;
export type NoteSource = keyof typeof noteSources;

export interface NoteInput {
  title: string;
  content: string;
  folderId: string | null;
  tags: string[];
  sourceType: NoteSource;
  sourceId?: string;
  sourceMessageIds?: string[];
}
export interface NoteItem extends Omit<NoteInput, 'content'> {
  id: string;
  summary: string;
  favorite: boolean;
  pinned: boolean;
  version: number;
  createdAt: string;
  updatedAt: string;
  deletedAt?: string;
}
export interface Note extends NoteItem { content: string; contentFormat: 'MARKDOWN'; }
export interface NoteFolder { id: string; name: string; parentId: string | null; }
export interface NoteTag { id: string; name: string; noteCount: number; }
export type NotePatch = Partial<Pick<Note, 'title' | 'content' | 'folderId' | 'tags' | 'favorite' | 'pinned'>>;
export type NoteFilter = 'all' | 'recent' | 'favorite' | 'pinned' | 'ai' | 'trash' | 'folder' | 'tag';
export type NoteOrder = 'updated' | 'created' | 'title' | 'oldest';
export interface NoteQuery { filter: NoteFilter; id?: string; keyword: string; order: NoteOrder; source?: NoteSource; page: number; }
export interface NotePage { items: NoteItem[]; total: number; }
export const pageSize = 30;

export interface NotesRepository {
  list(query: NoteQuery, signal?: AbortSignal): Promise<NotePage>;
  get(id: string, signal?: AbortSignal): Promise<Note>;
  create(input: NoteInput): Promise<Note>;
  update(id: string, patch: NotePatch, version: number): Promise<Note>;
  duplicate(id: string): Promise<Note>;
  trash(id: string): Promise<void>;
  restore(id: string): Promise<Note>;
  permanent(id: string): Promise<void>;
  folders(signal?: AbortSignal): Promise<NoteFolder[]>;
  saveFolder(folder: Omit<NoteFolder, 'id'>, id?: string): Promise<NoteFolder>;
  deleteFolder(id: string): Promise<void>;
  tags(signal?: AbortSignal): Promise<NoteTag[]>;
  saveTag(name: string, id?: string): Promise<NoteTag>;
  deleteTag(id: string): Promise<void>;
}
