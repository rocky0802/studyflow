<script setup lang="ts">
import { computed } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
const props=defineProps<{name:string}>();
const kinds=[
  [/^pdf$/,'PDF','file','#bc3541'],[/^docx?$/,'Word','file','#2366b9'],[/^(xlsx?|csv|tsv)$/,'表格','database','#13805a'],
  [/^pptx?$/,'演示','layers','#be5418'],[/^(txt|md|markdown)$/,'文本','file','var(--text-brand)'],
  [/^(py|java|[jt]sx?|json|html|css|sql|go|rs|cpp|c|h|xml|ya?ml|vue|sh|php|rb|kt)$/,'代码','file','var(--text-brand)'],
  [/^(zip|rar|7z)$/,'压缩包','layers','#a27218'],[/^(mp3|wav|m4a|webm)$/,'音频','mic','var(--text-brand)'],
  [/^(mp4|mov)$/,'视频','layers','var(--text-brand)'],[/.*/,'文件','file','var(--text-soft)']
] as const;
const kind=computed(()=>kinds.find(([pattern])=>pattern.test(props.name.split('.').pop()?.toLowerCase()||''))!);
</script>
<template><span class="file-badge" :style="{color:kind[3]}"><AppIcon :name="kind[2]" :size="19"/>{{kind[1]}}</span></template>
<style scoped>.file-badge{display:grid;place-items:center;gap:2px;font-weight:var(--font-weight-semibold);font-size:var(--font-size-label);background:color-mix(in srgb,currentColor 10%,transparent);border-radius:8px;min-width:46px;padding:6px 2px}</style>
