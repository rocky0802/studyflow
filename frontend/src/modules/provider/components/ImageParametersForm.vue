<script setup lang="ts">
import type { ImageParameters } from '../types/provider.types';
const values = defineModel<ImageParameters>({ required:true });
const props=defineProps<{ advanced?:boolean; allowed?:string[] }>();
function visible(key:string) { return !props.allowed || props.allowed.includes(key); }
const options = [
  { key:'size', title:'尺寸', values:['auto','1024x1024','1536x1024','1024x1536','1792x1024','1024x1792','512x512'] },
  { key:'quality', title:'质量', values:['auto','low','medium','high','standard','hd','xhigh','max'] },
  { key:'background', title:'背景', values:['auto','opaque','transparent'] },
  { key:'output_format', title:'格式', values:['png','jpeg','webp'] },
  { key:'response_format', title:'响应格式', values:['b64_json','url'] },
  { key:'style', title:'风格', values:['natural','vivid'] }
];
</script>
<template>
  <div class="image-params">
    <label v-if="visible('n')">张数<select v-model="values.n"><option :value="undefined">默认</option><option v-for="n in 4" :key="n" :value="n">{{ n }}</option></select></label>
    <label v-for="field in options.slice(0,advanced ? options.length : 2).filter(item=>visible(item.key))" :key="field.key">{{ field.title }}
      <select v-model="values[field.key]"><option :value="undefined">默认</option><option v-for="option in field.values" :key="option">{{ option }}</option></select>
    </label>
  </div>
</template>
<style scoped>
.image-params{display:flex;gap:10px;flex-wrap:wrap}.image-params label{display:flex;flex-direction:column;gap:4px;font-size:var(--font-size-xs);color:var(--text-soft)}.image-params select{color:var(--text);background:var(--surface-muted);border:1px solid var(--line);padding:6px;border-radius:7px;max-width:100%}
</style>
