<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref, useId } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import type { Conversation } from '../composables/useChatConversations';
const props = defineProps<{ conversation: Conversation }>();
const emit = defineEmits<{ rename: [title: string]; pin: []; delete: [] }>();
const open = ref(false);
const trigger = ref<HTMLButtonElement>();
const menu = ref<HTMLElement>();
const dialog = ref<HTMLDialogElement>();
const renameInput = ref<HTMLInputElement>();
const action = ref<'rename' | 'delete'>('rename');
const title = ref('');
const position = ref({ top: '0px', left: '0px' });
const id = useId();
const dialogTitle = computed(() => action.value === 'rename' ? '重命名对话' : '删除对话？');
function close(restore = false) { open.value = false; if (restore) trigger.value?.focus(); }
async function toggle() {
  if (open.value) { close(); return; }
  const bounds = trigger.value!.getBoundingClientRect();
  position.value = { left: `${Math.max(8, Math.min(bounds.right - 176, window.innerWidth - 184))}px`, top: `${bounds.bottom + 144 > window.innerHeight ? Math.max(8, bounds.top - 140) : bounds.bottom + 6}px` };
  open.value = true;
  await nextTick();
  menu.value?.querySelector<HTMLButtonElement>('button')?.focus();
}
async function showDialog(kind: 'rename' | 'delete') {
  close();
  action.value = kind;
  title.value = props.conversation.title;
  await nextTick();
  dialog.value?.showModal();
  if (kind === 'rename') { renameInput.value?.focus(); renameInput.value?.select(); }
}
function submit() {
  if (action.value === 'rename') { if (!title.value.trim()) return; emit('rename', title.value); }
  dialog.value?.close();
  if (action.value === 'delete') emit('delete');
}
function outside(event: PointerEvent) { if (!menu.value?.contains(event.target as Node) && !trigger.value?.contains(event.target as Node)) close(); }
function keydown(event: KeyboardEvent) {
  if (!open.value) return;
  if (event.key === 'Escape') { event.preventDefault(); close(true); return; }
  if (event.key === 'Tab') { close(true); return; }
  if (!['ArrowDown', 'ArrowUp', 'Home', 'End'].includes(event.key)) return;
  event.preventDefault();
  const items = Array.from(menu.value?.querySelectorAll<HTMLButtonElement>('button') || []);
  const index = items.indexOf(document.activeElement as HTMLButtonElement);
  items[event.key === 'Home' ? 0 : event.key === 'End' ? items.length - 1 : (index + (event.key === 'ArrowUp' ? -1 : 1) + items.length) % items.length]?.focus();
}
function closeOnScroll(event: Event) { if (!(event.target instanceof Node) || !menu.value?.contains(event.target)) close(); }
onMounted(() => { document.addEventListener('pointerdown', outside); document.addEventListener('keydown', keydown); window.addEventListener('resize', closeOnScroll); document.addEventListener('scroll', closeOnScroll, true); });
onUnmounted(() => { document.removeEventListener('pointerdown', outside); document.removeEventListener('keydown', keydown); window.removeEventListener('resize', closeOnScroll); document.removeEventListener('scroll', closeOnScroll, true); });
</script>
<template>
  <button ref="trigger" class="conversation-more" :class="{ 'is-open': open }" type="button" :aria-label="`更多操作：${conversation.title}`" :aria-expanded="open" aria-haspopup="menu" :aria-controls="id" title="对话操作" @click="toggle" @keydown.down.prevent="toggle"><AppIcon name="ellipsis" :size="17" /></button>
  <Teleport to="body">
    <div v-if="open" :id="id" ref="menu" class="conversation-menu" role="menu" :style="position" aria-label="对话操作">
      <button type="button" role="menuitem" @click="showDialog('rename')"><AppIcon name="pencil" :size="16" />重命名</button>
      <button type="button" role="menuitem" @click="emit('pin'); close(true)"><AppIcon :name="conversation.pinned ? 'pin-off' : 'pin'" :size="16" />{{ conversation.pinned ? '取消置顶' : '置顶对话' }}</button>
      <div class="conversation-menu-divider"></div>
      <button type="button" role="menuitem" class="danger" @click="showDialog('delete')"><AppIcon name="trash" :size="16" />删除对话</button>
    </div>
    <dialog ref="dialog" class="conversation-dialog" :aria-labelledby="`${id}-title`" @close="trigger?.focus()" @click="event => { if (event.target === dialog) dialog?.close(); }">
      <form @submit.prevent="submit">
        <span v-if="action === 'delete'" class="dialog-danger-icon"><AppIcon name="trash" :size="20" /></span>
        <h3 :id="`${id}-title`">{{ dialogTitle }}</h3>
        <template v-if="action === 'rename'"><label :for="`${id}-name`">对话名称</label><input :id="`${id}-name`" ref="renameInput" v-model="title" maxlength="200" required /></template>
        <p v-else>将删除“{{ conversation.title }}”及其中的消息，此操作无法撤销。</p>
        <div class="conversation-dialog-actions"><button type="button" autofocus @click="dialog?.close()">取消</button><button type="submit" :class="action === 'delete' ? 'danger-solid' : 'primary-solid'" :disabled="action === 'rename' && !title.trim()">{{ action === 'rename' ? '保存' : '确认删除' }}</button></div>
      </form>
    </dialog>
  </Teleport>
</template>
