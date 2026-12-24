<script setup lang="ts">
import { computed } from 'vue';
import katex from 'katex';
import 'katex/dist/katex.min.css';
const props = defineProps<{ latex: string; displayMode?: boolean }>();
const rendered = computed(() => { try { return { html: katex.renderToString(props.latex, { displayMode: props.displayMode ?? true, throwOnError: true, trust: false, strict: 'error', maxExpand: 1000, maxSize: 20, output: 'mathml' }), error: '' }; } catch { return { html: '', error: '公式解析失败，请检查 LaTeX 语法。源码已保留。' }; } });
</script>
<template><div class="ocr-formula-preview"><p v-if="rendered.error" class="ocr-inline-error" role="status">{{ rendered.error }}</p><div v-else v-html="rendered.html"></div></div></template>
