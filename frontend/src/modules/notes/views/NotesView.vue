<script setup lang="ts">
import { formatBusinessTime } from '../../../shared/utils/businessTime';
import { computed, onMounted, onUnmounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import AppIcon from '@/shared/components/AppIcon.vue';
import { useUserStore } from '@/modules/auth/stores/user.store';
import { notesApi } from '../api/notes.api';
import { useNotes } from '../composables/useNotes';
import { localNotes } from '../services/localNotes';
import { downloadNote, templates } from '../services/noteDocuments';
import { noteSources, type NoteFolder, type NoteItem, type NoteSource, type NoteTag } from '../types/notes';
import NoteAssistant from '../components/NoteAssistant.vue';
import NoteEditor from '../components/NoteEditor.vue';
import NoteList from '../components/NoteList.vue';
import NoteSidebar from '../components/NoteSidebar.vue';
import '../styles/notes.css';

const route = useRoute(), router = useRouter(), user = useUserStore();
const mockMode = import.meta.env.VITE_NOTES_MOCK === 'true';
const repository = () => mockMode ? localNotes(user.profile.id || localStorage.getItem('token') || '') : notesApi;
const n = useNotes(repository);
const { items, folders, tags, total, filter, filterId, keyword, order, source, page, loading, opening, error,
  note, title, content, saving, saveError, conflict, online, dirty, refresh, open, flush, select, mutate, update, create } = n;
const selectedId = ref(String(route.params.noteId || '')), sidebarOpen = ref(true), assistantOpen = ref(false);
const assistantSelection = ref(''), editor = ref<InstanceType<typeof NoteEditor>>(), actionItem = ref<NoteItem>();
const folderDialog = ref<{ item?: NoteFolder; name: string; parentId: string | null }>();
const tagDialog = ref<{ item?: NoteTag; name: string }>();
const templateOpen = ref(false), templateChoice = ref<string>(templates[0][0]);
const importOpen = ref(false), importTitle = ref(''), importText = ref('');
const dialogBusy = ref(false);
const exportOpen = ref(false), format = ref<'md' | 'txt'>('md');
const mobileList = ref(false);
const narrowViewport = matchMedia('(max-width: 760px)');
function closeMobileOnResize() { if (!narrowViewport.matches) mobileList.value = false; }
const filterName = computed(() => filter.value === 'folder' ? folders.value.find(f => f.id === filterId.value)?.name || '文件夹' : filter.value === 'tag' ? tags.value.find(t => t.id === filterId.value)?.name || '标签笔记' : '');
const wordCount = computed(() => content.value.replace(/\s/g, '').length);

onMounted(async () => {
  narrowViewport.addEventListener('change', closeMobileOnResize);
  await refresh(true);
  if (selectedId.value) await open(selectedId.value);
  else if (items.value[0]) await selectNote(items.value[0].id, false);
});
onUnmounted(() => narrowViewport.removeEventListener('change', closeMobileOnResize));
watch(() => route.params.noteId, value => { const id = String(value || ''); if (id && id !== note.value?.id) { selectedId.value = id; void open(id); } });

async function selectNote(id: string, push = true) {
  if (id === note.value?.id || !await flush()) return;
  selectedId.value = id;
  if (push) await router.push('/notes/' + encodeURIComponent(id));
  await open(id);
  mobileList.value = false;
}
function newNote() { templateOpen.value = true; }
async function runDialog(task: () => Promise<void>) {
  if (dialogBusy.value) return;
  dialogBusy.value = true;
  try { await task(); }
  catch (e) { error.value = e instanceof Error ? e.message : '操作失败，请重试。'; }
  finally { dialogBusy.value = false; }
}
function closeTemplate() { if (!dialogBusy.value) templateOpen.value = false; }
function closeNaming(kind: 'folder' | 'tag') {
  const dialog = kind === 'folder' ? folderDialog : tagDialog;
  if (!dialogBusy.value && (dialog.value?.name === (dialog.value?.item?.name ?? '') || confirm('确定放弃未保存的名称？'))) dialog.value = undefined;
}
function closeImport() {
  if (dialogBusy.value || ((importTitle.value || importText.value) && !confirm('确定放弃未导入的笔记内容？'))) return;
  importOpen.value = false; importTitle.value = ''; importText.value = '';
}
async function finishCreate() {
  const template = templates.find(([name]) => name === templateChoice.value);
  const created = await create({ title: template?.[0] || '无标题笔记', content: template?.[1] || '', folderId: filter.value === 'folder' ? filterId.value : null, tags: [], sourceType: 'MANUAL' });
  templateOpen.value = false; await refresh(true); await selectNote(created.id);
}
function newFolder(item?: NoteFolder) { folderDialog.value = { item, name: item?.name || '', parentId: item?.parentId || null }; actionItem.value = undefined; }
async function saveFolder() {
  const value = folderDialog.value;
  if (!value?.name.trim()) return;
  await mutate(repo => repo.saveFolder({ name: value.name.trim(), parentId: value.parentId }, value.item?.id));
  folderDialog.value = undefined;
}
async function deleteFolder(folder: NoteFolder) {
  if (confirm('删除文件夹后，其中笔记会移动到上级目录，继续吗？')) {
    await mutate(repo => repo.deleteFolder(folder.id));
    folderDialog.value = undefined;
    if (filter.value === 'folder' && filterId.value === folder.id) select('all');
  }
}
async function saveTag() {
  const value = tagDialog.value;
  if (!value?.name.trim()) return;
  await mutate(repo => repo.saveTag(value.name.trim(), value.item?.id));
  tagDialog.value = undefined;
}
async function deleteTag(tag: NoteTag) {
  if (confirm('删除标签「' + tag.name + '」吗？')) {
    await mutate(repo => repo.deleteTag(tag.id));
    tagDialog.value = undefined;
  }
}
function manage(item: NoteItem) { actionItem.value = actionItem.value?.id === item.id ? undefined : item; }
async function toggle(item: NoteItem, patch: { favorite?: boolean; pinned?: boolean }) {
  actionItem.value = undefined; await update(item, patch);
}
async function duplicate(item: NoteItem) {
  actionItem.value = undefined;
  const copy = await mutate(repo => repo.duplicate(item.id));
  await refresh(true); await selectNote(copy.id);
}
async function trash(item: NoteItem) {
  actionItem.value = undefined;
  if (!confirm('将「' + (item.title || '无标题笔记') + '」移至回收站吗？')) return;
  await mutate(repo => repo.trash(item.id));
  if (note.value?.id === item.id) { selectedId.value = ''; await router.push('/notes'); }
}
async function restore(item: NoteItem) { await mutate(repo => repo.restore(item.id)); }
async function permanent(item: NoteItem) {
  if (confirm('永久删除「' + (item.title || '无标题笔记') + '」吗？此操作无法恢复。')) await mutate(repo => repo.permanent(item.id));
}
async function moveNote(id: string, folderId: string) {
  const item = items.value.find(value => value.id === id);
  if (item) { actionItem.value = undefined; await update(item, { folderId }); }
}
async function importFile(file?: File) {
  if (!file) return;
  if (!/\.(md|markdown|txt)$/i.test(file.name) || file.size > 5 * 1024 * 1024) { error.value = '仅支持不超过 5 MB 的 Markdown 和 TXT 文件。'; return; }
  importTitle.value = file.name.replace(/\.[^.]+$/, '');
  importText.value = await file.text();
}
async function doImport() {
  if (!importTitle.value.trim() || !importText.value.trim()) return;
  const result = await create({ title: importTitle.value.trim(), content: importText.value, folderId: filter.value === 'folder' ? filterId.value : null, tags: [], sourceType: 'IMPORT' });
  importOpen.value = false; importTitle.value = ''; importText.value = ''; await refresh(true); await selectNote(result.id);
}
function applyAI(text: string, target: 'cursor' | 'end' | 'replace' | 'new') {
  if (target === 'new') {
    void create({ title: 'AI：' + (title.value || '学习笔记'), content: text, folderId: note.value?.folderId || null, tags: note.value?.tags || [], sourceType: 'AI_CHAT', sourceId: note.value?.id }).then(async result => { assistantOpen.value = false; await refresh(true); await selectNote(result.id); });
  } else { editor.value?.insert(text, target); assistantOpen.value = false; }
}
function exportNote() {
  if (!note.value) return;
  downloadNote({ ...note.value, title: title.value, content: content.value }, format.value,
    { title: true, time: true, source: noteSources[note.value.sourceType], tags: tags.value.filter(t => note.value?.tags.includes(t.id)).map(t => t.name) });
  exportOpen.value = false;
}
</script>

<template>
  <section class="nt-workspace">
    <div v-if="mockMode" class="nt-demo-banner"><AppIcon name="info" :size="14" />演示模式 · 笔记保存在当前用户浏览器 IndexedDB</div>
    <button v-if="!sidebarOpen" class="nt-open-nav nt-icon" title="展开笔记导航" aria-label="展开笔记导航" @click="sidebarOpen = true"><AppIcon name="panel-left" :size="18" /></button>
    <NoteSidebar v-if="sidebarOpen" :folders="folders" :tags="tags" :filter="filter" :filter-id="filterId" @select="select" @create="newNote" @import="importOpen = true" @close="sidebarOpen = false" @folder="newFolder" @tag="tagDialog = { item: $event, name: $event?.name || '' }" @move="moveNote" />
    <NoteList :items="items" :total="total" :page="page" :selected-id="selectedId" :filter="filter" :filter-name="filterName" :tags="tags" :keyword="keyword" :order="order" :source="source" :busy="loading" @select="id => id ? selectNote(id) : newNote()" @update:keyword="keyword = $event" @manage="manage" @page="page = $event" @order="order = $event" @source="source = $event" @restore="restore" @permanent="permanent" />
    <main class="nt-editor-panel">
      <header class="nt-editor-head">
        <button class="nt-mobile-list nt-icon" title="打开笔记列表" aria-label="打开笔记列表" @click="mobileList = !mobileList"><AppIcon name="list" :size="18" /></button>
        <div class="nt-editor-breadcrumb">{{ folders.find(f => f.id === note?.folderId)?.name || '未分类' }}<span v-if="note"> · {{ noteSources[note.sourceType] }}</span></div>
        <span v-if="note" class="nt-save-state" :class="{ error: saveError, saving }"><i></i>{{ saving ? '保存中…' : saveError ? '保存失败' : !online ? '离线草稿' : dirty ? '有未保存修改' : '已保存' }}</span>
        <button class="nt-icon" :disabled="!note" title="收藏笔记" aria-label="收藏笔记" @click="note && toggle(note, { favorite: !note.favorite })"><AppIcon name="check" :size="17" :class="{ 'nt-active-icon': note?.favorite }" /></button>
        <button class="nt-icon" :disabled="!note" title="导出笔记" aria-label="导出笔记" @click="exportOpen = true"><AppIcon name="download" :size="17" /></button>
        <button class="nt-assistant-trigger" :disabled="!note" @click="assistantOpen = !assistantOpen"><AppIcon name="brain" :size="16" />AI 助手</button>
        <button class="nt-icon" :disabled="!note" title="笔记操作" aria-label="笔记操作" @click="note && manage(note)"><AppIcon name="ellipsis" :size="18" /></button>
      </header>
      <div v-if="mobileList" v-overlay="() => mobileList = false" class="nt-mobile-list-drawer"><div class="nt-mobile-list-panel" role="dialog" aria-modal="true" aria-label="笔记列表"><button class="nt-icon" aria-label="关闭笔记列表" @click="mobileList = false"><AppIcon name="close" /></button><NoteList :items="items" :total="total" :page="page" :selected-id="selectedId" :filter="filter" :filter-name="filterName" :tags="tags" :keyword="keyword" :order="order" :source="source" :busy="loading" @select="id => { mobileList = false; selectNote(id) }" @update:keyword="keyword = $event" @manage="manage" @page="page = $event" @order="order = $event" @source="source = $event" @restore="restore" @permanent="permanent" /></div></div>
      <div v-if="opening" class="nt-editor-empty">正在加载笔记…</div>
      <div v-else-if="!note" class="nt-editor-empty"><span><AppIcon name="note" :size="28" /></span><h2>开始记录你的第一个知识点</h2><p>将课堂知识、学习灵感和 AI 生成的内容沉淀为自己的知识体系。</p><button class="nt-button nt-primary" @click="newNote"><AppIcon name="plus" :size="16" />新建笔记</button></div>
      <div v-else class="nt-editor-scroll">
        <div class="nt-document">
          <input class="nt-title-input" :value="title" :readonly="!!note.deletedAt" placeholder="无标题笔记" aria-label="笔记标题" @input="title = ($event.target as HTMLInputElement).value" />
          <div class="nt-document-meta"><span>创建于 {{ formatBusinessTime(note.createdAt) }}</span><span>· {{ wordCount }} 字</span><span v-for="tag in tags.filter(t => note?.tags.includes(t.id))" :key="tag.id" class="nt-inline-tag">{{ tag.name }}</span></div>
          <NoteEditor :key="note.id" ref="editor" v-model="content" :readonly="!!note.deletedAt" @assist="assistantSelection = $event; assistantOpen = true" />
        </div>
      </div>
      <div v-if="saveError || conflict" class="nt-editor-notice" role="alert"><AppIcon name="info" :size="15" />{{ conflict ? '服务器上的笔记已有更新，请重新加载后再继续。' : saveError }}<button @click="conflict ? open(note?.id || '') : flush()">重新加载/重试</button></div>
    </main>
    <NoteAssistant v-if="assistantOpen && note" :id="note.id" :text="content" :selection="assistantSelection" :local="mockMode" @close="assistantOpen = false" @apply="applyAI" />
    <div v-if="actionItem" class="nt-action-popover" @click.stop>
      <strong>{{ actionItem.title || '无标题笔记' }}</strong>
      <button @click="toggle(actionItem!, { favorite: !actionItem!.favorite })"><AppIcon name="check" :size="15" />{{ actionItem.favorite ? '取消收藏' : '收藏笔记' }}</button>
      <button @click="toggle(actionItem!, { pinned: !actionItem!.pinned })"><AppIcon name="pin" :size="15" />{{ actionItem.pinned ? '取消置顶' : '置顶笔记' }}</button>
      <button @click="duplicate(actionItem!)"><AppIcon name="copy" :size="15" />复制笔记</button>
      <button v-if="folders.length" @click="moveNote(actionItem!.id, folders[0].id)"><AppIcon name="layers" :size="15" />移动到 {{ folders[0].name }}</button>
      <button @click="actionItem = undefined; exportOpen = true"><AppIcon name="download" :size="15" />导出笔记</button>
      <button class="nt-danger" @click="trash(actionItem!)"><AppIcon name="trash" :size="15" />移至回收站</button>
    </div>
    <Teleport to="body">
      <div v-if="templateOpen" v-overlay="closeTemplate" class="nt-modal-backdrop"><section class="nt-dialog" role="dialog" aria-modal="true" aria-label="新建笔记"><header><h2>新建笔记</h2><button class="nt-icon" aria-label="关闭" :disabled="dialogBusy" @click="closeTemplate"><AppIcon name="close" /></button></header><div class="nt-template-grid"><button v-for="[name, body] in templates" :key="name" :class="{ selected: templateChoice === name }" @click="templateChoice = name"><AppIcon :name="name === '空白笔记' ? 'note' : 'book'" :size="18" /><strong>{{ name }}</strong><small>{{ body ? '预设结构' : '从空白开始' }}</small></button></div><footer><button class="nt-button" :disabled="dialogBusy" @click="closeTemplate">取消</button><button class="nt-button nt-primary" :disabled="dialogBusy" @click="runDialog(finishCreate)">创建笔记</button></footer></section></div>
      <div v-if="folderDialog" v-overlay="() => closeNaming('folder')" class="nt-modal-backdrop"><section class="nt-dialog nt-small-dialog" role="dialog" aria-modal="true" aria-label="文件夹设置"><header><h2>{{ folderDialog.item ? '重命名文件夹' : '新建文件夹' }}</h2><button class="nt-icon" aria-label="关闭" @click="closeNaming('folder')"><AppIcon name="close" /></button></header><label class="nt-field">文件夹名称<input v-model="folderDialog.name" maxlength="80" :disabled="dialogBusy" /></label><footer><button class="nt-button" :disabled="dialogBusy" @click="closeNaming('folder')">取消</button><button class="nt-button nt-primary" :disabled="dialogBusy || !folderDialog.name.trim()" @click="runDialog(saveFolder)">保存</button><button v-if="folderDialog.item" class="nt-button nt-danger" :disabled="dialogBusy" @click="runDialog(async () => { if (folderDialog?.item) await deleteFolder(folderDialog.item) })">删除</button></footer></section></div>
      <div v-if="tagDialog" v-overlay="() => closeNaming('tag')" class="nt-modal-backdrop"><section class="nt-dialog nt-small-dialog" role="dialog" aria-modal="true" aria-label="标签设置"><header><h2>{{ tagDialog.item ? '重命名标签' : '新建标签' }}</h2><button class="nt-icon" aria-label="关闭" @click="closeNaming('tag')"><AppIcon name="close" /></button></header><label class="nt-field">标签名称<input v-model="tagDialog.name" maxlength="40" :disabled="dialogBusy" /></label><footer><button class="nt-button" :disabled="dialogBusy" @click="closeNaming('tag')">取消</button><button class="nt-button nt-primary" :disabled="dialogBusy || !tagDialog.name.trim()" @click="runDialog(saveTag)">保存</button><button v-if="tagDialog.item" class="nt-button nt-danger" :disabled="dialogBusy" @click="runDialog(async () => { if (tagDialog?.item) await deleteTag(tagDialog.item) })">删除</button></footer></section></div>
      <div v-if="importOpen" v-overlay="closeImport" class="nt-modal-backdrop"><section class="nt-dialog" role="dialog" aria-modal="true" aria-label="导入笔记"><header><h2>导入笔记</h2><button class="nt-icon" aria-label="关闭" :disabled="dialogBusy" @click="closeImport"><AppIcon name="close" /></button></header><div class="nt-dialog-body"><label class="nt-drop-input"><AppIcon name="upload" :size="20" />选择 Markdown 或 TXT 文件<input type="file" accept=".md,.markdown,.txt,text/plain,text/markdown" :disabled="dialogBusy" @change="runDialog(() => importFile(($event.target as HTMLInputElement).files?.[0]))" /></label><label class="nt-field">笔记名称<input v-model="importTitle" :disabled="dialogBusy" /></label><textarea v-model="importText" class="nt-import-preview" aria-label="导入内容预览" placeholder="也可以直接粘贴文本内容" :disabled="dialogBusy"></textarea></div><footer><button class="nt-button" :disabled="dialogBusy" @click="closeImport">取消</button><button class="nt-button nt-primary" :disabled="dialogBusy || !importTitle.trim() || !importText.trim()" @click="runDialog(doImport)">导入</button></footer></section></div>
      <div v-if="exportOpen && note" v-overlay="() => exportOpen = false" class="nt-modal-backdrop"><section class="nt-dialog nt-small-dialog" role="dialog" aria-modal="true" aria-label="导出笔记"><header><h2>导出笔记</h2><button class="nt-icon" aria-label="关闭" @click="exportOpen = false"><AppIcon name="close" /></button></header><label class="nt-field">格式<select v-model="format"><option value="md">Markdown</option><option value="txt">纯文本</option></select></label><p class="nt-muted">PDF 与 Word 导出暂未接入。</p><footer><button class="nt-button" @click="exportOpen = false">取消</button><button class="nt-button nt-primary" @click="exportNote">下载</button></footer></section></div>
    </Teleport>
  </section>
</template>
