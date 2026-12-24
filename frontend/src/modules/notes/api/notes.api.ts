import { apiRequest } from '@/shared/api/client';
import { pageSize, type NotesRepository } from '../types/notes';

const notePath = (id: string) => `/notes/${encodeURIComponent(id)}`;
const folderPath = (id: string) => `/note-folders/${encodeURIComponent(id)}`;
const tagPath = (id: string) => `/note-tags/${encodeURIComponent(id)}`;
const json = (method: string, data?: unknown): RequestInit => ({ method, body: data === undefined ? undefined : JSON.stringify(data) });
const read = (signal?: AbortSignal): RequestInit => ({ signal: signal ? AbortSignal.any([signal, AbortSignal.timeout(15000)]) : undefined });

export const notesApi: NotesRepository = {
  list({ filter, id, keyword, order, source, page }, signal) {
    const query = new URLSearchParams({ filter, keyword, sort: order, page: String(page), pageSize: String(pageSize) });
    if (id && filter === 'folder') query.set('folderId', id);
    if (id && filter === 'tag') query.set('tagId', id);
    if (source) query.set('sourceType', source);
    return apiRequest(`/notes${filter === 'trash' ? '/trash' : ''}?${query}`, read(signal));
  },
  get: (id, signal) => apiRequest(notePath(id), read(signal)),
  create: input => apiRequest('/notes', json('POST', { ...input, contentFormat: 'MARKDOWN' })),
  update: (id, patch, version) => apiRequest(notePath(id), json('PATCH', { ...patch, version })),
  duplicate: id => apiRequest(`${notePath(id)}/duplicate`, json('POST')),
  trash: id => apiRequest(notePath(id), json('DELETE')),
  restore: id => apiRequest(`${notePath(id)}/restore`, json('POST')),
  permanent: id => apiRequest(`${notePath(id)}/permanent`, json('DELETE')),
  folders: signal => apiRequest('/note-folders', read(signal)),
  saveFolder: (folder, id) => apiRequest(id ? folderPath(id) : '/note-folders', json(id ? 'PATCH' : 'POST', folder)),
  deleteFolder: id => apiRequest(folderPath(id), json('DELETE')),
  tags: signal => apiRequest('/note-tags', read(signal)),
  saveTag: (name, id) => apiRequest(id ? tagPath(id) : '/note-tags', json(id ? 'PATCH' : 'POST', { name })),
  deleteTag: id => apiRequest(tagPath(id), json('DELETE'))
};
