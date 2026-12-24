import { ApiError } from '@/shared/api/client';
import { pageSize, type Note, type NoteFolder, type NoteTag, type NotesRepository } from '../types/notes';

interface Notebook { notes: Note[]; folders: NoteFolder[]; tags: NoteTag[]; }

function openDatabase(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    const request = indexedDB.open('studyflow-notes', 1);
    request.onupgradeneeded = () => request.result.createObjectStore('accounts');
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error);
    request.onblocked = () => reject(new Error('笔记数据库暂时被其他窗口占用'));
  });
}

export function localNotes(owner: string): NotesRepository {
  if (!owner) throw new Error('登录后可使用本机笔记');
  async function access<T>(mutate: boolean, run: (data: Notebook) => T): Promise<T> {
    const database = await openDatabase();
    try {
      return await new Promise<T>((resolve, reject) => {
        const transaction = database.transaction('accounts', mutate ? 'readwrite' : 'readonly');
        const table = transaction.objectStore('accounts');
        const request = table.get(owner);
        let result: T;
        let failure: unknown;
        request.onsuccess = () => {
          try {
            const data: Notebook = request.result ?? { notes: [], folders: [], tags: [] };
            result = run(data);
            if (mutate) table.put(data, owner);
          } catch (error) { failure = error; transaction.abort(); }
        };
        transaction.oncomplete = () => resolve(result);
        transaction.onabort = () => reject(failure ?? transaction.error ?? new Error('本机笔记保存失败'));
      });
    } finally { database.close(); }
  }
  function get(data: Notebook, id: string) {
    const note = data.notes.find(value => value.id === id);
    if (!note) throw new ApiError('找不到这条笔记', 404);
    return note;
  }
  function insert(data: Notebook, input: Parameters<NotesRepository['create']>[0]) {
    const now = new Date().toISOString();
    const note: Note = { ...input, id: crypto.randomUUID(), contentFormat: 'MARKDOWN', summary: summarize(input.content),
      favorite: false, pinned: false, version: 1, createdAt: now, updatedAt: now };
    data.notes.push(note);
    return note;
  }
  function revise(note: Note) { note.version++; note.updatedAt = new Date().toISOString(); }
  return {
    list: query => access(false, data => {
      const keyword = query.keyword.trim().toLowerCase();
      const recent = Date.now() - 7 * 86400000;
      const notes = data.notes.filter(note => {
        if (Boolean(note.deletedAt) !== (query.filter === 'trash') || query.source && note.sourceType !== query.source) return false;
        if (keyword && ![note.title, note.content, ...note.tags.map(id => data.tags.find(tag => tag.id === id)?.name || '')].some(value => value.toLowerCase().includes(keyword))) return false;
        switch (query.filter) {
          case 'recent': return Date.parse(note.updatedAt) >= recent;
          case 'favorite': return note.favorite;
          case 'pinned': return note.pinned;
          case 'ai': return note.sourceType === 'AI_CHAT';
          case 'folder': return note.folderId === query.id;
          case 'tag': return note.tags.includes(query.id || '');
          default: return true;
        }
      });
      notes.sort((a, b) => {
        if (query.filter === 'trash') return (b.deletedAt || '').localeCompare(a.deletedAt || '');
        return Number(b.pinned) - Number(a.pinned) || ({ updated: () => b.updatedAt.localeCompare(a.updatedAt),
          created: () => b.createdAt.localeCompare(a.createdAt), oldest: () => a.updatedAt.localeCompare(b.updatedAt),
          title: () => a.title.localeCompare(b.title, 'zh-CN') })[query.order]();
      });
      const start = (query.page - 1) * pageSize;
      return { items: notes.slice(start, start + pageSize).map(({ content: _content, contentFormat: _format, ...note }) => note), total: notes.length };
    }),
    get: id => access(false, data => get(data, id)),
    create: input => access(true, data => insert(data, input)),
    update: (id, patch, version) => access(true, data => {
      const note = get(data, id);
      if (note.version !== version || note.deletedAt) throw new ApiError('笔记已有更新，请先保留草稿再重新加载', 409);
      Object.assign(note, patch);
      note.summary = summarize(note.content);
      revise(note);
      return note;
    }),
    duplicate: id => access(true, data => {
      const { title, content, folderId, tags, sourceType, sourceId, sourceMessageIds } = get(data, id);
      return insert(data, { title: `${title.slice(0, 93)}（副本）`, content, folderId, tags, sourceType, sourceId, sourceMessageIds });
    }),
    trash: id => access(true, data => { const note = get(data, id); note.deletedAt = new Date().toISOString(); revise(note); }),
    restore: id => access(true, data => { const note = get(data, id); delete note.deletedAt; revise(note); return note; }),
    permanent: id => access(true, data => { if (!get(data, id).deletedAt) throw new ApiError('请先移至回收站', 409); data.notes = data.notes.filter(note => note.id !== id); }),
    folders: () => access(false, data => data.folders),
    saveFolder: (folder, id) => access(true, data => {
      const old = data.folders.find(item => item.id === id);
      if (id && !old) throw new ApiError('文件夹不存在', 404);
      if (folder.parentId && !data.folders.some(item => item.id === folder.parentId)) throw new ApiError('上级文件夹不存在', 404);
      for (let parent = folder.parentId; parent; parent = data.folders.find(item => item.id === parent)?.parentId ?? null) {
        if (parent === id) throw new ApiError('不能将文件夹移入自身或下级文件夹', 400);
      }
      if (data.folders.some(item => item.id !== id && item.parentId === folder.parentId && item.name === folder.name)) throw new ApiError('该位置已有同名文件夹', 409);
      if (old) return Object.assign(old, folder);
      const created = { ...folder, id: crypto.randomUUID() };
      data.folders.push(created);
      return created;
    }),
    deleteFolder: id => access(true, data => {
      const folder = data.folders.find(item => item.id === id);
      if (!folder) return;
      for (const child of data.folders.filter(item => item.parentId === id)) child.parentId = folder.parentId;
      for (const note of data.notes.filter(item => item.folderId === id)) { note.folderId = folder.parentId; revise(note); }
      data.folders = data.folders.filter(item => item.id !== id);
    }),
    tags: () => access(false, data => data.tags.map(tag => ({ ...tag, noteCount: data.notes.filter(note => !note.deletedAt && note.tags.includes(tag.id)).length }))),
    saveTag: (name, id) => access(true, data => {
      if (data.tags.some(tag => tag.id !== id && tag.name === name)) throw new ApiError('标签名称已存在', 409);
      const existing = data.tags.find(tag => tag.id === id);
      if (existing) { existing.name = name; return existing; }
      if (id) throw new ApiError('标签不存在', 404);
      const created = { id: crypto.randomUUID(), name, noteCount: 0 };
      data.tags.push(created);
      return created;
    }),
    deleteTag: id => access(true, data => {
      data.tags = data.tags.filter(tag => tag.id !== id);
      for (const note of data.notes.filter(item => item.tags.includes(id))) { note.tags = note.tags.filter(tag => tag !== id); revise(note); }
    })
  };
}

function summarize(content: string) {
  return content.replace(/^[\s#>*-]+/gm, '').replace(/\s+/g, ' ').trim().slice(0, 180);
}
