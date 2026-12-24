<script setup lang="ts">
import { computed, ref } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import type { NoteFilter, NoteFolder, NoteTag } from '../types/notes';
const props = defineProps<{ folders: NoteFolder[]; tags: NoteTag[]; filter: NoteFilter; filterId: string }>();
const emit = defineEmits<{ select: [filter: NoteFilter, id?: string]; create: []; import: []; close: [];
  folder: [folder?: NoteFolder]; tag: [tag?: NoteTag]; move: [noteId: string, folderId: string] }>();
const quick = [
  { id: 'all', icon: 'note', label: '全部笔记' }, { id: 'recent', icon: 'clock', label: '最近编辑' },
  { id: 'favorite', icon: 'check', label: '我的收藏' }, { id: 'pinned', icon: 'pin', label: '置顶笔记' },
  { id: 'ai', icon: 'brain', label: 'AI 生成笔记' }, { id: 'trash', icon: 'trash', label: '回收站' }
] as const;
const collapsed = ref(new Set<string>());
const rows = computed(() => {
  const result: Array<{ folder: NoteFolder; level: number; children: boolean }> = [];
  const visited = new Set<string>();
  function add(parent: string | null, level: number) {
    for (const folder of props.folders.filter(item => item.parentId === parent)) {
      if (visited.has(folder.id)) continue;
      visited.add(folder.id);
      const children = props.folders.some(item => item.parentId === folder.id);
      result.push({ folder, level, children });
      if (children && !collapsed.value.has(folder.id)) add(folder.id, level + 1);
    }
  }
  add(null, 0);
  return result;
});
function toggle(id: string) { if (collapsed.value.has(id)) collapsed.value.delete(id); else collapsed.value.add(id); }
function drop(event: DragEvent, id: string) {
  const noteId = event.dataTransfer?.getData('application/x-studyflow-note');
  if (noteId) emit('move', noteId, id);
}
</script>

<template>
  <aside class="nt-sidebar" aria-label="笔记导航">
    <header class="nt-panel-head"><h2>笔记空间</h2><button class="nt-icon" title="收起笔记导航" aria-label="收起笔记导航" @click="emit('close')"><AppIcon name="panel-left" :size="17" /></button></header>
    <div class="nt-sidebar-actions"><button class="nt-button nt-primary" @click="emit('create')"><AppIcon name="plus" :size="17" />新建笔记</button><button class="nt-icon nt-bordered" title="导入笔记" aria-label="导入笔记" @click="emit('import')"><AppIcon name="upload" :size="17" /></button></div>
    <div class="nt-sidebar-scroll">
      <nav aria-label="笔记分类" class="nt-nav">
        <button v-for="item in quick" :key="item.id" type="button" :aria-current="filter === item.id ? 'true' : undefined" @click="emit('select', item.id)"><AppIcon :name="item.icon" :size="17" />{{ item.label }}</button>
      </nav>
      <section class="nt-sidebar-group">
        <header><h3>文件夹</h3><button class="nt-icon" title="新建文件夹" aria-label="新建文件夹" @click="emit('folder')"><AppIcon name="plus" :size="16" /></button></header>
        <p v-if="!folders.length" class="nt-muted">暂无文件夹</p>
        <div v-for="{ folder, level, children } in rows" :key="folder.id" class="nt-tree-row" :style="{ paddingInlineStart: `${Math.min(level, 7) * 9}px` }" @dragover.prevent @drop.prevent="drop($event, folder.id)">
          <button v-if="children" class="nt-icon nt-tree-toggle" :aria-expanded="!collapsed.has(folder.id)" :title="collapsed.has(folder.id) ? '展开文件夹' : '折叠文件夹'" :aria-label="collapsed.has(folder.id) ? '展开文件夹' : '折叠文件夹'" @click="toggle(folder.id)"><AppIcon name="chevron" :size="13" :class="{ 'nt-turned': collapsed.has(folder.id) }" /></button>
          <button class="nt-tree-link" :aria-current="filter === 'folder' && filterId === folder.id ? 'true' : undefined" :title="folder.name" @click="emit('select', 'folder', folder.id)"><AppIcon name="layers" :size="15" /><span>{{ folder.name }}</span></button>
          <button class="nt-icon nt-row-action" :title="`管理 ${folder.name}`" :aria-label="`管理 ${folder.name}`" @click="emit('folder', folder)"><AppIcon name="ellipsis" :size="17" /></button>
        </div>
      </section>
      <section class="nt-sidebar-group">
        <header><h3>标签</h3><button class="nt-icon" title="新建标签" aria-label="新建标签" @click="emit('tag')"><AppIcon name="plus" :size="16" /></button></header>
        <p v-if="!tags.length" class="nt-muted">暂无标签</p>
        <div v-for="tag in tags" :key="tag.id" class="nt-tree-row">
          <button class="nt-tree-link" :aria-current="filter === 'tag' && filterId === tag.id ? 'true' : undefined" :title="tag.name" @click="emit('select', 'tag', tag.id)"><span class="nt-tag-mark">#</span><span>{{ tag.name }}</span><small>{{ tag.noteCount }}</small></button>
          <button class="nt-icon nt-row-action" :title="`管理 ${tag.name}`" :aria-label="`管理 ${tag.name}`" @click="emit('tag', tag)"><AppIcon name="ellipsis" :size="17" /></button>
        </div>
      </section>
    </div>
  </aside>
</template>
