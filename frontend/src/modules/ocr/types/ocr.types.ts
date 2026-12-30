export type OcrMode = 'GENERAL' | 'HANDWRITING' | 'FORMULA' | 'TABLE' | 'QUESTION' | 'DOCUMENT';
export type OcrTaskStatus = 'PENDING' | 'UPLOADING' | 'QUEUED' | 'PREPROCESSING' | 'PROCESSING' | 'PARSING' | 'COMPLETED' | 'FAILED' | 'CANCELED';
export interface OcrPoint { x: number; y: number }
export interface OcrTextBlock { id: string; text: string; needsReview?: boolean; polygon?: OcrPoint[]; confidence?: number; type?: string; pageNumber?: number }
export interface OcrFormula { id: string; latex: string; displayMode: boolean }
export interface OcrCell { text: string; rowSpan?: number; colSpan?: number; confidence?: number }
export interface OcrTable { id: string; title?: string; headerRows: number; rows: OcrCell[][] }
export interface OcrQuestion { id: string; number?: string; type?: string; stem: string; options?: { label: string; text: string }[]; answer?: string; explanation?: string; imageReferences?: string[] }
export interface OcrResult {
  taskId: string; originalText: string; editedText?: string; markdown?: string; latex?: string;
  blocks?: OcrTextBlock[]; formulas?: OcrFormula[]; tables?: OcrTable[]; questions?: OcrQuestion[];
  structuredData?: unknown; confidence?: number; imageWidth?: number; imageHeight?: number; wordCount?: number; version?: number;
}
export type OcrAdvancedOption = 'orientation' | 'paragraphs' | 'tables' | 'formulas' | 'layout';
export interface OcrEngine {
  id: string; name: string; type: 'OCR' | 'VISION_MODEL'; available: boolean; modelId?: string;
  supportedModes: OcrMode[]; supportedLanguages: string[]; options?: OcrAdvancedOption[]; unavailableReason?: string; thirdParty?: boolean;
}
export interface OcrCapabilities {
  engines: OcrEngine[]; languages: { id: string; name: string }[];
  maxFileSize: number; maxPixels: number; maxBatchSize: number; maxConcurrency: number;
  cancellation: boolean; history: boolean; resultEditing: boolean;
  integrations?: { notes: boolean; knowledge: boolean; ai: boolean };
}
export interface OcrTask {
  id: string; fileId?: string; fileName: string; fileSize: number; imageUrl?: string; mode: OcrMode;
  engineId: string; engineName?: string; language: string; status: OcrTaskStatus; progress?: number;
  durationMs?: number; errorMessage?: string; createdAt: string; completedAt?: string;
}
export interface OcrSettings { mode: OcrMode; engineId: string; language: string; options: OcrAdvancedOption[]; range: 'IMAGE' | 'CROP'; splitRatio?: number }
export interface OcrImageEdit { rotation: number; splitRatio?: number; crop?: { x: number; y: number; width: number; height: number } }
export interface OcrItem {
  localId: string; file?: File; previewUrl?: string; width: number; height: number; edit: OcrImageEdit;
  task: OcrTask; result?: OcrResult; originalResult?: OcrResult; text: string; dirty: boolean; stale: boolean; sample?: boolean;
  resultEdit?: OcrImageEdit; savedText?: string; structuredDirty?: boolean;
}
export interface OcrPage<T> { items: T[]; total: number; page: number; pageSize: number }
export interface OcrHistoryQuery { keyword: string; mode: string; status: string; date: string; page: number }
export const ocrModes: { id: OcrMode; label: string; short: string; description: string; icon: 'scan' | 'pencil' | 'brain' | 'grid' | 'book' | 'file' }[] = [
  { id: 'GENERAL', label: '通用文字', short: '文字', description: '教材 · 文档 · 截图', icon: 'scan' },
  { id: 'HANDWRITING', label: '手写笔记', short: '手写', description: '课堂笔记 · 教师板书', icon: 'pencil' },
  { id: 'FORMULA', label: '数学公式', short: '公式', description: '公式提取 · LaTeX', icon: 'brain' },
  { id: 'TABLE', label: '表格识别', short: '表格', description: '行列结构 · 实验数据', icon: 'grid' },
  { id: 'QUESTION', label: '试题识别', short: '试题', description: '题干 · 选项 · 原文答案', icon: 'book' },
  { id: 'DOCUMENT', label: '文档识别', short: '文档', description: '扫描图片 · 文档版面', icon: 'file' },
];
export const statusLabels: Record<OcrTaskStatus, string> = { PENDING: '等待上传', UPLOADING: '上传中', QUEUED: '等待识别', PREPROCESSING: '图片预处理中', PROCESSING: '正在识别', PARSING: '正在解析结果', COMPLETED: '识别完成', FAILED: '识别失败', CANCELED: '已取消' };
export const isTerminal = (status: OcrTaskStatus) => ['COMPLETED', 'FAILED', 'CANCELED'].includes(status);
