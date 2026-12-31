import type { OcrImageEdit } from '../types/ocr.types';
export const imageLimits = { maxFileSize: 20 * 1024 * 1024, maxPixels: 16_000_000, maxDimension: 16384, maxBatchSize: 10 };
export const imageAccept = 'image/jpeg,image/png,image/webp';
export async function imageSignature(file: Blob): Promise<string | undefined> {
  const bytes = new Uint8Array(await file.slice(0, 32).arrayBuffer());
  if (bytes[0] === 0xff && bytes[1] === 0xd8 && bytes[2] === 0xff) return 'image/jpeg';
  if ([137, 80, 78, 71, 13, 10, 26, 10].every((v, n) => bytes[n] === v)) return 'image/png';
  if (String.fromCharCode(...bytes.slice(0, 4)) === 'RIFF' && String.fromCharCode(...bytes.slice(8, 12)) === 'WEBP') return 'image/webp';
  return undefined;
}
export async function validateImage(file: File, limits = imageLimits) {
  if (!file.size) throw new Error(`${file.name} 是空文件，请重新选择。`);
  if (file.size > limits.maxFileSize) throw new Error(`${file.name} 超出单张 ${Math.floor(limits.maxFileSize / 1024 / 1024)} MB 限制。`);
  const mime = await imageSignature(file);
  if (!mime || (file.type && file.type !== mime && file.type !== 'image/jpg')) throw new Error(`${file.name} 的真实格式不受支持，请使用 JPG、PNG 或 WebP 图片。`);
  // Check header dimensions before asking the browser to allocate a decoded bitmap.
  const header = new DataView(await file.slice(0, 256 * 1024).arrayBuffer());
  let width = 0, height = 0;
  if (mime === 'image/png' && header.byteLength >= 24) { width = header.getUint32(16); height = header.getUint32(20); }
  if (mime === 'image/jpeg') {
    let at = 2;
    while (at + 8 < header.byteLength) {
      if (header.getUint8(at) !== 255) break;
      const marker = header.getUint8(at + 1); const length = header.getUint16(at + 2);
      if ([192, 193, 194, 195, 197, 198, 199, 201, 202, 203, 205, 206, 207].includes(marker)) { height = header.getUint16(at + 5); width = header.getUint16(at + 7); break; }
      if (length < 2) break; at += 2 + length;
    }
  }
  if (mime === 'image/webp' && header.byteLength >= 30) {
    const tag = String.fromCharCode(...new Uint8Array(header.buffer, 12, 4));
    if (tag === 'VP8X') { width = 1 + header.getUint8(24) + (header.getUint8(25) << 8) + (header.getUint8(26) << 16); height = 1 + header.getUint8(27) + (header.getUint8(28) << 8) + (header.getUint8(29) << 16); }
    if (tag === 'VP8 ') { width = header.getUint16(26, true) & 16383; height = header.getUint16(28, true) & 16383; }
    if (tag === 'VP8L') { const bits = header.getUint32(21, true); width = 1 + (bits & 16383); height = 1 + ((bits >>> 14) & 16383); }
  }
  if (!width || !height) throw new Error(`${file.name} 的图片头无法解析，请重新导出为标准 JPG、PNG 或 WebP。`);
  checkDimensions(width, height, limits);
  const normalized = new File([file], file.name, { type: mime });
  const bitmap = await createImageBitmap(normalized).catch(() => { throw new Error(`${file.name} 无法解码，图片可能已损坏。`); });
  try { checkDimensions(bitmap.width, bitmap.height, limits); return { file: normalized, width: bitmap.width, height: bitmap.height }; }
  finally { bitmap.close(); }
}
function checkDimensions(width: number, height: number, limits: typeof imageLimits) {
  if (width * height > limits.maxPixels || Math.max(width, height) > limits.maxDimension) throw new Error(`图片像素过大，请压缩至 ${limits.maxPixels / 10000} 万像素、单边 ${limits.maxDimension} 像素以内。`);
}
export async function editedImage(file: File, edit: OcrImageEdit): Promise<File> {
  if (!edit.rotation && !edit.crop) return file;
  const bitmap = await createImageBitmap(file);
  try {
    const crop = edit.crop || { x: 0, y: 0, width: bitmap.width, height: bitmap.height };
    const sideways = Math.abs(edit.rotation / 90) % 2 === 1;
    const canvas = document.createElement('canvas'); canvas.width = Math.round(sideways ? crop.height : crop.width); canvas.height = Math.round(sideways ? crop.width : crop.height);
    const context = canvas.getContext('2d'); if (!context) throw new Error('浏览器无法进行图片处理。');
    context.translate(canvas.width / 2, canvas.height / 2); context.rotate(edit.rotation * Math.PI / 180);
    context.drawImage(bitmap, crop.x, crop.y, crop.width, crop.height, -crop.width / 2, -crop.height / 2, crop.width, crop.height);
    const blob = await new Promise<Blob>((resolve, reject) => canvas.toBlob(value => value ? resolve(value) : reject(new Error('处理后的图片生成失败。')), 'image/png'));
    return new File([blob], `${file.name.replace(/\.[^.]+$/, '')}-edited.png`, { type: 'image/png' });
  } finally { bitmap.close(); }
}
/** Replaceable platform hooks for a future Capacitor adapter; no browser key storage. */
export const ocrPlatform = { validateImage, editedImage, createPreview: (file: Blob) => URL.createObjectURL(file), releasePreview: (url: string) => URL.revokeObjectURL(url) };
