import type { OcrItem } from '../types/ocr.types';
export const ocrDemoEnabled = import.meta.env.DEV && import.meta.env.VITE_OCR_DEMO === 'true';
export function createOcrSample(): OcrItem {
  const text = '# 高等数学 · 导数与微分\n\n## 1. 导数的定义\n设函数 y = f(x) 在点 x₀ 的某个邻域内有定义。当自变量的增量趋于零时，若函数增量与自变量增量之比的极限存在，则称函数在该点可导。\n\n## 2. 几何意义\n导数表示曲线在某一点处切线的斜率，也描述函数在这一点的瞬时变化率。\n\n## 3. 学习提示\n- 先理解极限，再记忆求导公式。\n- 可导一定连续，连续不一定可导。\n- 结合函数图像理解导数的正负。\n\n> 这是一份明确标记的示例内容，不是对用户图片的识别结果。';
  const result = { taskId: '', originalText: text, formulas: [{ id: 'sample-formula', latex: "f'(x_0)=\\lim_{\\Delta x\\to 0}\\frac{f(x_0+\\Delta x)-f(x_0)}{\\Delta x}", displayMode: true }], tables: [{ id: 'sample-table', title: '基本求导公式（示例）', headerRows: 1, rows: [[{ text: '函数' }, { text: '导数' }], [{ text: '常数 C' }, { text: '0' }], [{ text: 'sin x' }, { text: 'cos x' }]] }] };
  return { localId: crypto.randomUUID(), width: 0, height: 0, edit: { rotation: 0 }, text, dirty: false, stale: false, sample: true, result, originalResult: structuredClone(result), task: { id: '', fileName: '高等数学课堂笔记-示例.png', fileSize: 0, mode: 'GENERAL', engineId: '', language: 'zh-CN', status: 'COMPLETED', createdAt: new Date().toISOString() } };
}
