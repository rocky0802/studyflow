<script setup lang="ts">
import { computed } from 'vue';
import { renderMarkdown } from '../utils/renderMarkdown';
import 'katex/dist/katex.min.css';
import '../styles/markdown.css';
const props = defineProps<{ content: string; sources?: readonly { url: string }[]; math?: boolean }>();
const html = computed(() => renderMarkdown(props.content, props.sources, props.math));
</script>
<template><div class="markdown-body" v-html="html"></div></template>
