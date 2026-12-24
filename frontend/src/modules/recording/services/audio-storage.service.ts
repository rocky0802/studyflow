const DB_NAME = 'studyflow-recordings';
const DB_VERSION = 1;
const CHUNKS = 'chunks';
const AUDIO = 'audio';

function openDb(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    if (!('indexedDB' in window)) return reject(new Error('当前浏览器不支持本地音频存储。'));
    const request = indexedDB.open(DB_NAME, DB_VERSION);
    request.onupgradeneeded = () => {
      const db = request.result;
      if (!db.objectStoreNames.contains(CHUNKS)) db.createObjectStore(CHUNKS, { keyPath: 'key' });
      if (!db.objectStoreNames.contains(AUDIO)) db.createObjectStore(AUDIO, { keyPath: 'id' });
    };
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error || new Error('无法打开本地音频存储。'));
  });
}

export async function saveChunk(recordingId: string, index: number, blob: Blob) {
  const db = await openDb();
  await new Promise<void>((resolve, reject) => {
    const tx = db.transaction(CHUNKS, 'readwrite');
    tx.objectStore(CHUNKS).put({ key: `${recordingId}:${index}`, recordingId, index, blob });
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(tx.error || new Error('录音分片保存失败。'));
  });
  db.close();
}

export async function assembleChunks(recordingId: string, mimeType: string): Promise<Blob> {
  const db = await openDb();
  const rows = await new Promise<Array<{ index: number; blob: Blob }>>((resolve, reject) => {
    const tx = db.transaction(CHUNKS, 'readonly');
    const request = tx.objectStore(CHUNKS).getAll();
    request.onsuccess = () => resolve((request.result as Array<{ recordingId: string; index: number; blob: Blob }>).filter(row => row.recordingId === recordingId).sort((a, b) => a.index - b.index));
    request.onerror = () => reject(request.error || new Error('无法读取录音分片。'));
  });
  db.close();
  return new Blob(rows.map(row => row.blob), { type: mimeType });
}

export async function saveAudio(id: string, blob: Blob) {
  const db = await openDb();
  await new Promise<void>((resolve, reject) => {
    const tx = db.transaction(AUDIO, 'readwrite');
    tx.objectStore(AUDIO).put({ id, blob });
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(tx.error || new Error('音频保存失败。'));
  });
  db.close();
}

export async function readAudio(id: string): Promise<Blob | undefined> {
  const db = await openDb();
  const row = await new Promise<{ blob: Blob } | undefined>((resolve, reject) => {
    const request = db.transaction(AUDIO, 'readonly').objectStore(AUDIO).get(id);
    request.onsuccess = () => resolve(request.result as { blob: Blob } | undefined);
    request.onerror = () => reject(request.error);
  });
  db.close();
  return row?.blob;
}

export async function deleteAudio(id: string) {
  const db = await openDb();
  await new Promise<void>((resolve, reject) => {
    const tx = db.transaction([AUDIO, CHUNKS], 'readwrite');
    tx.objectStore(AUDIO).delete(id);
    const request = tx.objectStore(CHUNKS).openCursor();
    request.onsuccess = () => {
      const cursor = request.result as IDBCursorWithValue | null;
      if (!cursor) return;
      if (cursor.value.recordingId === id) cursor.delete();
      cursor.continue();
    };
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(tx.error);
  });
  db.close();
}

export async function deleteChunks(id: string) {
  const db = await openDb();
  await new Promise<void>((resolve, reject) => {
    const tx = db.transaction(CHUNKS, 'readwrite');
    const request = tx.objectStore(CHUNKS).openCursor();
    request.onsuccess = () => {
      const cursor = request.result as IDBCursorWithValue | null;
      if (!cursor) return;
      if (cursor.value.recordingId === id) cursor.delete();
      cursor.continue();
    };
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(tx.error);
  });
  db.close();
}
