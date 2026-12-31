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
    request.onsuccess = () => {
      const db = request.result;
      db.onversionchange = () => db.close();
      resolve(db);
    };
    request.onerror = () => reject(request.error || new Error('无法打开本地音频存储。'));
  });
}

async function write(stores: string[], action: (tx: IDBTransaction) => void) {
  const db = await openDb();
  try {
    await new Promise<void>((resolve, reject) => {
      const tx = db.transaction(stores, 'readwrite');
      tx.oncomplete = () => resolve();
      tx.onabort = () => reject(tx.error ?? new Error('本地音频事务已取消。'));
      action(tx);
    });
  } finally { db.close(); }
}

function chunkKeys(id: string) {
  return IDBKeyRange.bound(`${id}:`, `${id}:\uffff`);
}

export function saveChunk(recordingId: string, index: number, blob: Blob) {
  return write([CHUNKS], tx => {
    tx.objectStore(CHUNKS).put({ key: `${recordingId}:${index}`, recordingId, index, blob });
  });
}

export function saveAudio(id: string, blob: Blob) {
  return write([AUDIO, CHUNKS], tx => {
    tx.objectStore(AUDIO).put({ id, blob });
    tx.objectStore(CHUNKS).delete(chunkKeys(id));
  });
}

export async function readAudio(id: string): Promise<Blob | undefined> {
  const db = await openDb();
  try {
    const row = await new Promise<{ blob: Blob } | undefined>((resolve, reject) => {
      const tx = db.transaction(AUDIO, 'readonly');
      const request = tx.objectStore(AUDIO).get(id);
      tx.oncomplete = () => resolve(request.result);
      tx.onabort = () => reject(tx.error ?? new Error('无法读取本机音频。'));
    });
    return row?.blob;
  } finally { db.close(); }
}

async function selectSavedAudio(ids: string[], remove: boolean): Promise<Set<string>> {
  const found = new Set<string>();
  if (!ids.length) return found;
  const db = await openDb();
  try {
    return await new Promise<Set<string>>((resolve, reject) => {
      const tx = remove ? db.transaction([AUDIO, CHUNKS], 'readwrite') : db.transaction(AUDIO, 'readonly');
      const store = tx.objectStore(AUDIO);
      for (const id of new Set(ids)) {
        const request = store.count(id);
        request.onsuccess = () => {
          if (!request.result) return;
          found.add(id);
          if (remove) {
            store.delete(id);
            tx.objectStore(CHUNKS).delete(chunkKeys(id));
          }
        };
      }
      tx.oncomplete = () => resolve(found);
      tx.onabort = () => reject(tx.error ?? new Error('本地音频操作失败。'));
    });
  } finally { db.close(); }
}

export const savedAudioIds = (ids: string[]) => selectSavedAudio(ids, false);
export const deleteSavedAudio = (ids: string[]) => selectSavedAudio(ids, true);

export function deleteAudio(id: string) {
  return write([AUDIO, CHUNKS], tx => {
    tx.objectStore(AUDIO).delete(id);
    tx.objectStore(CHUNKS).delete(chunkKeys(id));
  });
}

export function deleteChunks(id: string) {
  return write([CHUNKS], tx => { tx.objectStore(CHUNKS).delete(chunkKeys(id)); });
}
