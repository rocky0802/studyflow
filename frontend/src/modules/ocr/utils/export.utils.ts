import type { OcrTable } from '../types/ocr.types';
export function csvCell(text: string): string {
  // Excel also interprets formula prefixes after whitespace, tabs and line breaks.
  const safe = /^[\s\uFEFF]*[=+@-]/u.test(text) || /^[\t\r\n]/u.test(text) ? `'${text}` : text;
  return `"${safe.replace(/"/g, '""')}"`;
}
export function tableCsv(table: OcrTable): string { return table.rows.map(row => row.map(cell => csvCell(cell.text)).join(',')).join('\r\n'); }
export function tableMarkdown(table: OcrTable): string {
  const rows = table.rows.map(row => `| ${row.map(cell => cell.text.replace(/\|/g, '\\|').replace(/\r?\n/g, '<br>')).join(' | ')} |`);
  if (rows.length) rows.splice(1, 0, `| ${table.rows[0]!.map(() => '---').join(' | ')} |`);
  return rows.join('\n');
}
export function downloadText(name: string, content: string, format: 'txt' | 'md' | 'tex' | 'csv' | 'json') {
  const types = { txt: 'text/plain', md: 'text/markdown', tex: 'application/x-latex', csv: 'text/csv', json: 'application/json' };
  const blob = new Blob([format === 'csv' ? '\uFEFF' : '', content], { type: `${types[format]};charset=utf-8` });
  const url = URL.createObjectURL(blob); const link = document.createElement('a');
  link.href = url; link.download = `${name.replace(/\.[^.]+$/, '').replace(/[<>:"/\\|?*\u0000-\u001f]/g, '_') || 'OCR识别结果'}.${format}`;
  link.click(); window.setTimeout(() => URL.revokeObjectURL(url), 1000);
}
export function formatBytes(bytes: number) { return bytes < 1024 * 1024 ? `${Math.max(1, Math.round(bytes / 1024))} KB` : `${(bytes / 1024 / 1024).toFixed(1)} MB`; }
