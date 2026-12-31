import { formatBusinessTime } from '../../../shared/utils/businessTime';
import type { Note, NoteInput } from '../types/notes';

export const templates = [
  ['空白笔记', ''], ['课堂笔记', '## 课程主题\n\n## 课堂记录\n\n## 关键概念\n\n## 课后问题'],
  ['康奈尔笔记', '## 课程主题\n\n学习日期：\n\n## 核心问题\n\n## 课堂记录\n\n## 重点知识\n\n## 课后总结\n\n## 待复习内容'],
  ['阅读笔记', '## 书名与作者\n\n## 核心观点\n\n## 摘录与思考'],
  ['错题整理', '## 原题\n\n## 我的解法\n\n## 错因\n\n## 正确解法'], ['实验记录', '## 实验目标\n\n## 步骤与条件\n\n## 数据与结论'],
  ['科研文献阅读', '## 文献信息\n\n## 研究问题\n\n## 方法与结果\n\n## 局限与启发'],
  ['考试复习提纲', '## 暂未掌握\n\n## 重点知识\n\n## 练习与复盘'], ['项目开发笔记', '## 项目目标\n\n## 实现记录\n\n## 待办'],
  ['每日学习总结', '## 今日进展\n\n## 关键收获\n\n## 明日安排']
] as const;

export function downloadNote(note: Pick<Note, 'title' | 'content' | 'createdAt'> & { sourceType: NoteInput['sourceType']; sourceId?: string; sourceMessageIds?: string[] },
  format: 'md' | 'txt', metadata: { title: boolean; time: boolean; tags: string[]; source: string }) {
  const markdown = format === 'md';
  const text = [metadata.title ? (markdown ? '# ' : '') + (note.title || '无标题笔记') : '',
    metadata.time ? `创建于 ${formatBusinessTime(note.createdAt)}` : '',
    metadata.tags.length ? `标签：${metadata.tags.join('、')}` : '',
    metadata.source ? `来源：${[metadata.source, note.sourceId, note.sourceMessageIds?.join('、')].filter(Boolean).join(' · ')}` : '',
    markdown ? note.content : note.content.replace(/^#{1,6}[ \t]+/gm, '').replace(/\*\*([^*\n]+)\*\*|~~([^~\n]+)~~/g, (_, bold, strike) => bold ?? strike)
  ].filter(Boolean).join('\n\n');
  const url = URL.createObjectURL(new Blob([text], { type: markdown ? 'text/markdown;charset=utf-8' : 'text/plain;charset=utf-8' }));
  const link = document.createElement('a');
  link.href = url;
  link.download = `${(note.title || '无标题笔记').replace(/[<>:"/\\|?*\u0000-\u001f]/g, '_').slice(0, 100)}.${format}`;
  link.click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

let incoming: { owner: string; note: Partial<NoteInput> } | undefined;
export function offerNote(owner: string, note: Partial<NoteInput>) { incoming = { owner, note }; }
export function takeOfferedNote(owner: string) {
  const value = incoming;
  incoming = undefined;
  return value?.owner === owner ? value.note : undefined;
}
