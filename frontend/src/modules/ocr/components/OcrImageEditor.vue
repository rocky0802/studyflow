<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import { imageAccept } from '../utils/image.utils';
import type { OcrImageEdit, OcrItem, OcrPoint } from '../types/ocr.types';
const props = defineProps<{ item?: OcrItem; busy: boolean; loading: boolean; maxSize: number; highlighted: string; allowSplit?: boolean }>();
const emit = defineEmits<{ files: [files: File[]]; edit: [edit: OcrImageEdit]; remove: []; highlight: [id: string] }>();
const picker = ref<HTMLInputElement>(); const camera = ref<HTMLInputElement>(); const viewport = ref<HTMLElement>(); const panel = ref<HTMLElement>();
const scale = ref(1); const pan = reactive({ x: 0, y: 0 }); const cropMode = ref(false); const showBoxes = ref(true); const draggingOver = ref(false); const imageFailed = ref(false);
const size = reactive({ width: 600, height: 420 }); const cropStart = ref<OcrPoint>(); const cropEnd = ref<OcrPoint>(); const pointers = new Map<number, OcrPoint>();
let lastDistance = 0; let observer: ResizeObserver | undefined;
const imageRect = computed(() => !cropMode.value && props.item?.edit.crop ? props.item.edit.crop : { x: 0, y: 0, width: props.item?.width || 1, height: props.item?.height || 1 });
const rotation = computed(() => cropMode.value ? 0 : props.item?.edit.rotation || 0);
const hasEdits = computed(() => Boolean(props.item?.edit.rotation || props.item?.edit.crop || props.item?.edit.splitRatio));
const imageHint = computed(() => {
  const edit = props.item?.edit;
  if (props.allowSplit && edit?.splitRatio) return `分栏 ${Math.round(edit.splitRatio * 100)}% · 先左后右`;
  return edit?.rotation || edit?.crop ? '识别时使用裁剪 / 旋转后的图片' : '识别时使用原图';
});
// The divider follows the displayed (already rotated and cropped) bitmap.
const splitStyle = computed(() => {
  const sideways = rotation.value % 180 !== 0;
  const { width, height } = imageRect.value;
  return {
    width: `${(sideways ? height : width) * scale.value}px`,
    height: `${(sideways ? width : height) * scale.value}px`,
    transform: `translate(calc(-50% + ${pan.x}px), calc(-50% + ${pan.y}px))`,
  };
});
function setSplit(ratio?: number) {
  if (!props.allowSplit || !props.item?.file || props.busy || cropMode.value) return;
  const splitRatio = ratio == null ? undefined : Math.min(.95, Math.max(.05, ratio));
  if (splitRatio !== props.item.edit.splitRatio) emit('edit', { ...props.item.edit, splitRatio });
}
function dragSplit(event: PointerEvent) {
  const handle = event.currentTarget as HTMLElement;
  if (event.type === 'pointerdown') handle.setPointerCapture(event.pointerId);
  if (!handle.hasPointerCapture(event.pointerId)) return;
  const bounds = handle.parentElement!.getBoundingClientRect();
  if (bounds.width) setSplit((event.clientX - bounds.left) / bounds.width);
}
const imageStyle = computed(() => ({ width: `${imageRect.value.width}px`, height: `${imageRect.value.height}px`, transform: `translate(calc(-50% + ${pan.x}px), calc(-50% + ${pan.y}px)) scale(${scale.value}) rotate(${rotation.value}deg)` }));
const cropSelection = computed(() => cropStart.value && cropEnd.value ? { x: Math.min(cropStart.value.x, cropEnd.value.x), y: Math.min(cropStart.value.y, cropEnd.value.y), width: Math.abs(cropEnd.value.x - cropStart.value.x), height: Math.abs(cropEnd.value.y - cropStart.value.y) } : undefined);
const boxes = computed(() => props.item?.result?.blocks?.filter(block => block.polygon?.length && props.item?.result?.imageWidth && props.item?.result?.imageHeight) || []);
function fit() {
  const sideways = Math.abs(rotation.value / 90) % 2 === 1;
  scale.value = Math.min((size.width - 52) / (sideways ? imageRect.value.height : imageRect.value.width), (size.height - 52) / (sideways ? imageRect.value.width : imageRect.value.height), 1);
  scale.value = Math.max(.01, scale.value); pan.x = 0; pan.y = 0;
}
function zoom(factor: number) { scale.value = Math.max(.01, Math.min(8, scale.value * factor)); }
function choose(event: Event) { const input = event.target as HTMLInputElement; if (input.files) emit('files', Array.from(input.files)); input.value = ''; }
function drop(event: DragEvent) { draggingOver.value = false; if (!props.busy && event.dataTransfer?.files) emit('files', Array.from(event.dataTransfer.files)); }
function rotate(value: number) { if (props.item) emit('edit', { ...props.item.edit, splitRatio: undefined, rotation: (props.item.edit.rotation + value + 360) % 360 }); }
function toggleCrop() { cropMode.value = !cropMode.value; cropStart.value = undefined; cropEnd.value = undefined; requestAnimationFrame(fit); }
function chooseRange(crop: boolean) {
  if (!props.item?.file || props.busy) return;
  if (cropMode.value !== crop) toggleCrop();
  if (!crop && props.item.edit.crop) emit('edit', { rotation: props.item.edit.rotation });
}
defineExpose({ cropMode, chooseRange });
function applyCrop() { const crop = cropSelection.value; if (!crop || crop.width < 4 || crop.height < 4 || !props.item) return; emit('edit', { rotation: props.item.edit.rotation, crop: { x: Math.round(crop.x), y: Math.round(crop.y), width: Math.round(crop.width), height: Math.round(crop.height) } }); cropMode.value = false; requestAnimationFrame(fit); }
function point(event: PointerEvent): OcrPoint {
  const bounds = viewport.value?.querySelector('.ocr-image-stage')?.getBoundingClientRect();
  return { x: Math.max(0, Math.min(props.item?.width || 0, bounds ? (event.clientX - bounds.left) / scale.value : 0)), y: Math.max(0, Math.min(props.item?.height || 0, bounds ? (event.clientY - bounds.top) / scale.value : 0)) };
}
function down(event: PointerEvent) {
  if (!props.item?.previewUrl || (event.target instanceof Element && event.target.closest('button,input,a'))) return; (event.currentTarget as HTMLElement).setPointerCapture(event.pointerId);
  pointers.set(event.pointerId, { x: event.clientX, y: event.clientY }); lastDistance = 0;
  if (cropMode.value) { cropStart.value = point(event); cropEnd.value = point(event); }
}
function move(event: PointerEvent) {
  const old = pointers.get(event.pointerId); if (!old) return;
  pointers.set(event.pointerId, { x: event.clientX, y: event.clientY });
  if (cropMode.value) { cropEnd.value = point(event); return; }
  if (pointers.size === 2) {
    const [a, b] = [...pointers.values()]; const distance = Math.hypot(a!.x - b!.x, a!.y - b!.y);
    if (lastDistance) zoom(distance / lastDistance); lastDistance = distance;
  } else { pan.x += event.clientX - old.x; pan.y += event.clientY - old.y; }
}
function up(event: PointerEvent) { pointers.delete(event.pointerId); lastDistance = 0; }
function polygon(points: OcrPoint[]) {
  const item = props.item; if (!item?.result?.imageWidth || !item.result.imageHeight) return '';
  const edit = item.resultEdit || item.edit; const crop = edit.crop || { width: item.width, height: item.height };
  const sideways = Math.abs(edit.rotation / 90) % 2 === 1;
  return points.map(p => {
    const x = p.x * (sideways ? crop.height : crop.width) / item.result!.imageWidth!;
    const y = p.y * (sideways ? crop.width : crop.height) / item.result!.imageHeight!;
    const mapped = edit.rotation === 90 ? { x: y, y: crop.height - x } : edit.rotation === 180 ? { x: crop.width - x, y: crop.height - y } : edit.rotation === 270 ? { x: crop.width - y, y: x } : { x, y };
    return `${mapped.x},${mapped.y}`;
  }).join(' ');
}
async function fullscreen() { try { if (document.fullscreenElement) await document.exitFullscreen(); else await panel.value?.requestFullscreen(); } catch { /* Browser may deny fullscreen; normal preview remains available. */ } }
watch(() => [props.item?.localId, props.item?.previewUrl, props.item?.edit.rotation, props.item?.edit.crop], () => { imageFailed.value = false; cropMode.value = false; pointers.clear(); requestAnimationFrame(fit); });
function paste(event: ClipboardEvent) {
  if (props.busy || event.defaultPrevented || (event.target instanceof HTMLElement && (event.target.closest('input,textarea,[contenteditable],dialog')))) return;
  const files = Array.from(event.clipboardData?.items || []).filter(item => item.kind === 'file' && item.type.startsWith('image/')).map(item => item.getAsFile()).filter((file): file is File => Boolean(file));
  if (files.length) { event.preventDefault(); emit('files', files); }
}
onMounted(() => { observer = new ResizeObserver(entries => { const rect = entries[0]?.contentRect; if (rect) { size.width = rect.width; size.height = rect.height; fit(); } }); if (viewport.value) observer.observe(viewport.value); document.addEventListener('paste', paste); });
onBeforeUnmount(() => { observer?.disconnect(); document.removeEventListener('paste', paste); pointers.clear(); });
</script>
<template>
  <section ref="panel" class="ocr-panel ocr-original" @dragover.prevent="draggingOver = true" @dragleave.prevent="draggingOver = false" @drop.prevent="drop">
    <header class="ocr-panel-heading"><div><span class="ocr-step">01</span><h2>原始图片</h2><span v-if="item" class="ocr-pill">{{ item.sample ? '示例图片' : '本地预览' }}</span></div><button class="ocr-text-button" :disabled="busy || loading" @click="picker?.click()"><AppIcon name="upload" :size="15" />{{ item ? '添加图片' : '选择文件' }}</button></header>
    <input ref="picker" type="file" :accept="imageAccept" multiple hidden @change="choose" /><input ref="camera" type="file" :accept="imageAccept" capture="environment" hidden @change="choose" />
    <div class="ocr-image-toolbar" :class="{ 'is-empty': !item }">
      <template v-if="item?.previewUrl && !item.sample">
        <button v-if="allowSplit && item.file" class="ocr-split-toggle" :aria-pressed="item.edit.splitRatio != null" :disabled="busy || cropMode"
          title="拖动分隔线，先识别左栏再识别右栏" @click="setSplit(item.edit.splitRatio == null ? 0.5 : undefined)">分栏</button>
        <button title="缩小" aria-label="缩小" :disabled="cropMode" @click="zoom(.8)"><AppIcon name="zoom-out" :size="17" /></button><button title="恢复原始比例" aria-label="恢复原始比例" :disabled="cropMode" class="ocr-zoom-value" @click="scale = 1; pan.x = 0; pan.y = 0">{{ Math.round(scale * 100) }}%</button><button title="放大" aria-label="放大" :disabled="cropMode" @click="zoom(1.25)"><AppIcon name="zoom-in" :size="17" /></button><span class="ocr-divider"></span>
        <button title="适应窗口" aria-label="适应窗口" @click="fit"><AppIcon name="maximize" :size="17" /></button><button title="向左旋转 90 度" aria-label="向左旋转 90 度" :disabled="busy || cropMode" @click="rotate(-90)"><AppIcon name="rotate-left" :size="17" /></button><button title="向右旋转 90 度" aria-label="向右旋转 90 度" :disabled="busy || cropMode" @click="rotate(90)"><AppIcon name="rotate-right" :size="17" /></button><button title="手动裁剪识别区域" aria-label="手动裁剪识别区域" :aria-pressed="cropMode" :disabled="busy || !item.file" @click="toggleCrop"><AppIcon name="crop" :size="17" /></button><span class="ocr-divider"></span>
        <button title="恢复原图" aria-label="恢复原图" :disabled="busy || !hasEdits" @click="emit('edit', { rotation: 0 })"><AppIcon name="refresh" :size="17" /></button><button title="全屏预览" aria-label="全屏预览" @click="fullscreen"><AppIcon name="external" :size="17" /></button><button class="ocr-toolbar-last" title="移除当前图片" aria-label="移除当前图片" :disabled="busy" @click="emit('remove')"><AppIcon name="trash" :size="17" /></button>
      </template><span v-else><AppIcon name="image" :size="16" />{{ item?.sample ? '示例内容 · 仅用于体验结果编辑' : '支持拖拽、粘贴或拍照上传' }}</span>
    </div>
    <div ref="viewport" class="ocr-image-viewport" :class="{ 'drag-over': draggingOver, 'crop-active': cropMode }" @wheel="event => { if (item?.previewUrl && !cropMode) { event.preventDefault(); zoom(event.deltaY > 0 ? .9 : 1.1); } }" @pointerdown="down" @pointermove="move" @pointerup="up" @pointercancel="up">
      <div v-if="!item" class="ocr-dropzone" @pointerdown.stop>
        <div class="ocr-upload-symbol"><AppIcon name="scan" :size="34" /><span><AppIcon name="plus" :size="14" /></span></div><h3>{{ loading ? '正在校验图片…' : '把学习资料，变成可编辑的文字' }}</h3><p>将图片拖到这里，或从设备中选择文件</p><button class="ocr-button primary" :disabled="loading" @click="picker?.click()"><AppIcon name="upload" :size="17" />上传图片</button><button class="ocr-text-button ocr-camera" :disabled="loading" @click="camera?.click()"><AppIcon name="camera" :size="17" />拍照上传</button><small>JPG / PNG / WebP · 单张不超过 {{ Math.floor(maxSize / 1024 / 1024) }} MB</small><span class="ocr-paste-hint"><kbd>Ctrl</kbd> + <kbd>V</kbd> 粘贴图片 <span>Mac 使用 ⌘ V</span></span>
      </div>
      <div v-else-if="item.previewUrl && !imageFailed" class="ocr-image-stage" :style="imageStyle">
        <div class="ocr-image-clip"><img :src="item.previewUrl" alt="当前待识别的原始图片" draggable="false" :style="{ width: `${item.width}px`, height: `${item.height}px`, left: `${-imageRect.x}px`, top: `${-imageRect.y}px` }" @error="imageFailed = true" /></div>
        <svg v-if="cropMode" class="ocr-crop-overlay" :viewBox="`0 0 ${item.width} ${item.height}`"><rect v-if="cropSelection" v-bind="cropSelection" :stroke-width="2 / scale" /></svg>
        <svg v-else-if="showBoxes && !item.stale && boxes.length" class="ocr-box-overlay" :viewBox="`0 0 ${imageRect.width} ${imageRect.height}`"><polygon v-for="block in boxes" :key="block.id" :points="polygon(block.polygon!)" :class="{ active: highlighted === block.id }" :stroke-width="1.5 / scale" tabindex="0" role="button" :aria-label="`定位文字：${block.text}`" @pointerdown.stop @mouseenter="emit('highlight', block.id)" @focus="emit('highlight', block.id)" @click.stop="emit('highlight', block.id)" @keydown.enter="emit('highlight', block.id)" /></svg>
      </div>
      <div v-else class="ocr-empty"><AppIcon name="image" :size="36" /><h3>{{ imageFailed ? '图片预览加载失败' : '原始图片未在本机保留' }}</h3><p>{{ item.sample ? '这是一份学习笔记结果示例，可在右侧体验编辑和导出。' : '可继续校对右侧结果，重新编辑图片需要再次选择原文件。' }}</p><button class="ocr-button" @click="picker?.click()">重新选择图片</button></div>
      <div v-if="allowSplit && item?.file && item.edit.splitRatio != null && !cropMode && item.previewUrl && !imageFailed" class="ocr-split-layer" :style="splitStyle">
        <div class="ocr-split-handle" role="slider" aria-label="左右栏分隔线" :tabindex="busy ? -1 : 0" :aria-disabled="busy"
          aria-valuemin="5" aria-valuemax="95" :aria-valuenow="Math.round(item.edit.splitRatio * 100)"
          :style="{ left: item.edit.splitRatio * 100 + '%' }"
          @pointerdown.stop.prevent="dragSplit" @pointermove.stop="dragSplit"
          @keydown.left.prevent="setSplit(item.edit.splitRatio - 0.01)" @keydown.right.prevent="setSplit(item.edit.splitRatio + 0.01)">
          <span aria-hidden="true">{{ Math.round(item.edit.splitRatio * 100) }}%</span>
        </div>
      </div>
      <div v-if="cropMode" class="ocr-crop-actions" @pointerdown.stop><span>在原图上拖动选择区域</span><button @click="toggleCrop">取消</button><button class="primary" :disabled="!cropSelection || cropSelection.width < 4 || cropSelection.height < 4" @click="applyCrop">应用裁剪</button></div>
    </div>
    <footer class="ocr-image-footer"><span v-if="item">{{ item.width ? `${item.width} × ${item.height} px` : '图片尺寸未提供' }} <span class="ocr-dot">·</span> {{ imageHint }}</span><span v-else><AppIcon name="lock" :size="13" />点击识别前，图片保留在本机</span><label v-if="boxes.length"><input v-model="showBoxes" type="checkbox" />识别框</label><span v-else-if="item?.previewUrl">滚轮缩放 · 拖拽移动</span></footer>
  </section>
</template>
