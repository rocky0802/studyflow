<script setup lang="ts">
import type { References } from '../api/images.api';
const refs=defineModel<References>({required:true});
defineProps<{ max:number }>();
function files(event:Event) { return Array.from((event.target as HTMLInputElement).files || []); }
</script>
<template>
  <div class="image-references">
    <label>参考图（最多 {{ max }} 张）<input type="file" :multiple="max>1" accept="image/png,image/jpeg,image/webp" @change="refs.files=files($event)" /></label>
    <label>透明 PNG 遮罩（可选）<input type="file" accept="image/png" @change="refs.mask=files($event)[0]" /></label>
    <small>单图最多 5 MB，整个请求最多 6 MB。{{ refs.files.map(f=>f.name).join('、') }}</small>
  </div>
</template>
<style scoped>.image-references{display:flex;flex-wrap:wrap;gap:8px;font-size:var(--font-size-xs);color:var(--text-soft);overflow-wrap:anywhere}.image-references label{display:grid;gap:4px;max-width:100%}.image-references input{width:185px;max-width:100%}.image-references small{flex-basis:100%}</style>
