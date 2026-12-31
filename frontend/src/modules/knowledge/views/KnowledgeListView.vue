<script setup lang="ts">
import { ref } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import KnowledgeSettings from '../components/KnowledgeSettings.vue';
import { knowledgeApi } from '../api/knowledge.api';
import { useKnowledge } from '../composables/useKnowledge';
import { categories,formatDate,formatBytes,type KnowledgeBase,type KnowledgeViewMode } from '../types/knowledge.types';
import '../styles/knowledge.css';
import '../styles/workspace.css';
const {bases,statistics,error,loading,refresh,page,total,keyword,category,sort}=useKnowledge();
const view=ref<KnowledgeViewMode>('grid'),dialog=ref(false),editing=ref<KnowledgeBase>(),menu=ref('');
function edit(b?:KnowledgeBase) {editing.value=b;dialog.value=true;menu.value='';}
async function action(b:KnowledgeBase,what:string) {
  menu.value='';
  try {
    if(what==='pin') await knowledgeApi.save({pinned:!b.pinned},b.id);
    if(what==='delete' && confirm(`删除「${b.name}」及其资料和索引？该操作不可撤销。`)) await knowledgeApi.remove(b.id);
    if(what==='index' && confirm('重新索引会替换原片段并可能产生模型费用，继续吗？')) await knowledgeApi.rebuild(b.id);
    await refresh();
  } catch(e) {error.value=(e as Error).message;}
}
</script>
<template>
  <div class="knowledge-page" @click="menu=''" @keydown.esc="menu=''">
    <header class="knowledge-heading"><div><p class="knowledge-eyebrow">LEARNING LIBRARY</p><h2>个人知识库</h2><p>整理学习资料，带着来源查证每个答案。</p></div>
      <div class="knowledge-heading-actions"><button class="knowledge-ghost" :disabled="loading" @click="refresh"><AppIcon name="refresh" :size="16"/>刷新</button><button class="knowledge-primary" @click="edit()"><AppIcon name="plus" :size="16"/>新建知识库</button></div></header>
    <div v-if="error" class="knowledge-alert" role="alert">{{error}}<button @click="refresh">重试</button></div>
    <section v-if="statistics" class="knowledge-stats">
      <article><span class="knowledge-stat-icon blue"><AppIcon name="book"/></span><div><small>知识库总数</small><strong>{{statistics.totalKnowledgeBases}}</strong></div></article>
      <article><span class="knowledge-stat-icon purple"><AppIcon name="file"/></span><div><small>学习资料总数</small><strong>{{statistics.totalDocuments}}</strong></div></article>
      <article><span class="knowledge-stat-icon green"><AppIcon name="check"/></span><div><small>已解析 / 已索引</small><strong>{{statistics.parsedDocuments}} / {{statistics.readyDocuments}}</strong></div></article>
      <article><span class="knowledge-stat-icon orange"><AppIcon name="database"/></span><div><small>资料总大小</small><strong>{{formatBytes(statistics.totalStorageBytes)}}</strong></div></article>
    </section>
    <section class="knowledge-toolbar"><div class="knowledge-search"><AppIcon name="search" :size="16"/><input v-model="keyword" placeholder="搜索名称、简介或标签"/></div>
      <select v-model="category" aria-label="分类"><option value="">全部分类</option><option v-for="c in categories" :key="c">{{c}}</option></select>
      <select v-model="sort" aria-label="排序"><option value="updated">最近更新</option><option value="created">创建时间</option><option value="documents">文件数量</option></select>
      <div class="knowledge-view-switch"><button v-for="v in (['grid','list'] as const)" :key="v" :class="{active:view===v}" :aria-label="v==='grid'?'卡片':'列表'" @click="view=v"><AppIcon :name="v" :size="16"/></button></div>
    </section>
    <div v-if="loading&&!bases.length" class="knowledge-skeleton"><span v-for="i in 4" :key="i"/></div>
    <section v-else-if="bases.length" class="knowledge-base-grid" :class="`is-${view}`">
      <article v-for="b in bases" :key="b.id" class="knowledge-base-card" tabindex="0" @click="$router.push('/knowledge/'+b.id)" @keydown.enter.self="$router.push('/knowledge/'+b.id)">
        <header><span class="knowledge-base-icon"><AppIcon :name="b.icon==='database'?'database':b.icon==='file'?'file':'book'"/></span><div class="knowledge-base-title"><h3>{{b.name}}</h3><small>{{b.category}} · {{formatBytes(b.totalSize)}}</small></div>
          <button class="knowledge-icon-button" aria-label="更多操作" @click.stop="menu=menu===b.id?'':b.id"><AppIcon name="ellipsis"/></button>
          <div v-if="menu===b.id" class="knowledge-action-menu" @click.stop><button @click="edit(b)">编辑信息</button><button @click="action(b,'pin')">{{b.pinned?'取消置顶':'置顶'}}</button><button @click="action(b,'index')">重新索引</button><button class="danger" @click="action(b,'delete')">删除知识库</button></div>
        </header><p>{{b.description||'还没有添加简介'}}</p>
        <div class="knowledge-tags"><span v-if="b.pinned">置顶</span><span v-for="t in b.tags.slice(0,3)" :key="t">{{t}}</span><span v-if="b.strategy==='KEYWORD'">关键词检索</span><span v-else-if="!b.embeddingModelId">未配置向量</span></div>
        <footer><span>{{b.documentCount}} 份资料 · {{b.readyDocumentCount}} 份已索引</span><time>{{formatDate(b.updatedAt)}}</time></footer>
      </article>
    </section>
    <section v-else-if="!error" class="knowledge-empty"><span class="knowledge-empty-icon"><AppIcon name="book" :size="28"/></span><h3>{{keyword||category?'没有符合条件的知识库':'创建你的第一个知识库'}}</h3><p>从课程讲义、论文或一篇笔记开始。</p><button class="knowledge-primary" @click="edit()">新建知识库</button></section>
    <nav v-if="total>24" class="kb-pager"><button :disabled="page===1" @click="page--">上一页</button>{{page}} / {{Math.ceil(total/24)}}<button :disabled="page*24>=total" @click="page++">下一页</button></nav>
    <KnowledgeSettings v-if="dialog" :base="editing" @close="dialog=false" @saved="dialog=false;refresh()"/>
  </div>
</template>
