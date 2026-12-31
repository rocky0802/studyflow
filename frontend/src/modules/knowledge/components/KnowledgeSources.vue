<script setup lang="ts">
import type { KnowledgeCitation } from '../types/knowledge.types';
defineProps<{items?:KnowledgeCitation[];debug?:boolean}>();
</script>
<template>
  <div v-if="items?.length" class="kb-sources">
    <details v-for="(c,i) in items" :key="c.id" :open="debug">
      <summary>[{{i+1}}] {{c.documentName}} <span v-if="c.documentId">· {{c.pageNumber?`第 ${c.pageNumber} 页`:c.section||`片段 ${c.chunkIndex+1}`}}</span></summary>
      <template v-if="c.documentId"><small>{{c.score!=null?`余弦 ${c.score.toFixed(4)}`:'关键词命中'}}{{c.rerankScore!=null?` · 重排 ${c.rerankScore.toFixed(4)} · ${c.originalRank} → ${i+1}`:''}}</small>
        <small v-if="debug">{{c.rankScore!=null?`排序分 ${c.rankScore.toFixed(5)} · `:''}}{{c.pageNumber&&c.section?`${c.section} · `:''}}{{c.id}}</small>
        <p>{{c.content}}</p><RouterLink :to="{path:'/knowledge/'+c.knowledgeBaseId,query:{doc:c.documentId,chunk:c.id,position:c.chunkIndex}}">定位原文</RouterLink></template>
    </details>
  </div>
</template>
<style scoped>
.kb-sources{margin:10px 0;display:grid;gap:5px;font-size:var(--font-size-helper);overflow-wrap:anywhere}.kb-sources details{background:var(--app-bg);border:1px solid var(--line);border-radius:9px;padding:9px 11px}.kb-sources summary,.kb-sources a{color:var(--accent);cursor:pointer}.kb-sources p{white-space:pre-wrap;line-height:1.7;max-height:240px;overflow:auto}.kb-sources small{display:block;margin-top:8px;color:var(--text-soft)}
</style>
