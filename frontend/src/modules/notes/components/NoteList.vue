<script setup lang="ts">
import { computed } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import { noteSources, pageSize, type NoteFilter, type NoteItem, type NoteOrder, type NoteSource, type NoteTag } from '../types/notes';

const props = defineProps<{ items: NoteItem[]; total: number; page: number; selectedId: string; filter: NoteFilter; filterName: string; tags: NoteTag[]; keyword: string; order: NoteOrder; source: NoteSource | ''; busy: boolean }>();
const emit = defineEmits<{ select: [id: string]; 'update:keyword': [value: string]; manage: [item: NoteItem]; page: [page: number]; order: [order: NoteOrder]; source: [source: NoteSource | '']; restore: [item: NoteItem]; permanent: [item: NoteItem] }>();
const heading = computed(() => props.filterName || ({ folder: '文件夹', tag: '标签笔记', all: '全部笔记', recent: '最近编辑', favorite: '我的收藏', pinned: '置顶笔记', ai: 'AI 生成笔记', trash: '回收站' }[props.filter]));
const pageCount = computed(() => Math.max(1, Math.ceil(props.total / pageSize)));
function date(value: string) { return new Intl.DateTimeFormat('zh-CN', { month: 'numeric', day: 'numeric', hour: '2-digit', minute: '2-digit' }).format(new Date(value)); }
</script>

<template>
  <section class="nt-list-panel" aria-label="笔记列表">
    <header class="nt-list-head"><h2>{{ heading }}</h2><small>{{ total }} 篇笔记</small></header>
    <div class="nt-list-controls">
      <label class="nt-search"><AppIcon name="search" :size="15" /><input :value="keyword" placeholder="搜索标题、正文和标签" aria-label="搜索笔记" @input="$emit('update:keyword', ($event.target as HTMLInputElement).value)" /></label>
      <div class="nt-list-filter"><label><span class="sr-only">笔记排序</span><select :value="order" @change="emit('order', ($event.target as HTMLSelectElement).value as NoteOrder)"><option value="updated">最近编辑</option><option value="created">最近创建</option><option value="title">标题名称</option><option value="oldest">最早编辑</option></select></label><label><span class="sr-only">来源筛选</span><select :value="source" @change="emit('source', ($event.target as HTMLSelectElement).value as NoteSource | '')"><option value="">所有来源</option><option v-for="(label, key) in noteSources" :key="key" :value="key">{{ label }}</option></select></label></div>
    </div>
    <div v-if="busy && !items.length" class="nt-list-skeleton" aria-label="正在加载"><i v-for="index in 4" :key="index"></i></div>
    <div v-else class="nt-note-list">
      <article v-for="item in items" :key="item.id" :draggable="!item.deletedAt" class="nt-note-row" :class="{ 'is-selected': item.id === selectedId }" @dragstart="event => { event.dataTransfer?.setData('application/x-studyflow-note', item.id); if (event.dataTransfer) event.dataTransfer.effectAllowed = 'move'; }">
        <button class="nt-note-open" type="button" :aria-current="item.id === selectedId ? 'true' : undefined" @click="emit('select', item.id)">
          <strong>{{ item.title || '无标题笔记' }}</strong>
          <span class="nt-note-summary">{{ item.summary || '暂无正文' }}</span>
          <span class="nt-note-meta"><time>{{ date(item.updatedAt) }}</time><span>{{ noteSources[item.sourceType] }}</span><AppIcon v-if="item.pinned" name="pin" :size="12" /><span v-if="item.favorite">已收藏</span><span v-for="tag in tags.filter(t => item.tags.includes(t.id)).slice(0, 2)" :key="tag.id" class="nt-inline-tag">{{ tag.name }}</span></span>
        </button>
        <button v-if="!item.deletedAt" type="button" class="nt-icon nt-row-menu" title="笔记操作" aria-label="笔记操作" @click="emit('manage', item)"><AppIcon name="ellipsis" :size="16" /></button>
        <span v-if="filter === 'trash'" class="nt-trash-actions"><span>{{ item.deletedAt ? date(item.deletedAt) : '' }}</span><span class="nt-row-buttons"><button type="button" class="nt-inline-action" @click.stop="emit('restore', item)">恢复</button><button type="button" class="nt-inline-action nt-danger" @click.stop="emit('permanent', item)">永久删除</button></span></span>
      </article>
      <div v-if="!items.length" class="nt-list-empty"><AppIcon :name="filter === 'trash' ? 'trash' : 'note'" :size="24" /><strong>{{ keyword ? '没有匹配的笔记' : filter === 'trash' ? '回收站为空' : '开始记录你的第一个知识点' }}</strong><p>{{ keyword ? '试试其他关键词。' : filter === 'trash' ? '移至回收站的笔记会显示在这里。' : '选择一个模板创建课堂笔记、复习提纲或实验记录。' }}</p><button v-if="filter !== 'trash' && !keyword" class="nt-inline-action" @click="emit('select', '')">新建笔记</button></div>
    </div>
    <footer v-if="pageCount > 1" class="nt-pagination"><button :disabled="busy || page === 1" @click="emit('page', page - 1)">上一页</button><span>{{ page }} / {{ pageCount }}</span><button :disabled="busy || page >= pageCount" @click="emit('page', page + 1)">下一页</button></footer>
  </section>
</template>
