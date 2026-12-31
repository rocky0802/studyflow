<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref, useId, watch } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import { dialogOverlay as vDialogOverlay } from '@/shared/directives/overlay';
const props = defineProps<{ open: boolean; title: string; busy?: boolean }>();
const emit = defineEmits<{ close: [] }>();
const dialog = ref<HTMLDialogElement>(); const id = useId();
let previousFocus: HTMLElement | null = null;
function sync() {
  if (!dialog.value) return;
  if (props.open && !dialog.value.open) { previousFocus = document.activeElement as HTMLElement; dialog.value.showModal(); }
  if (!props.open && dialog.value.open) { dialog.value.close(); previousFocus?.focus(); }
}
function close() { if (!props.busy) emit('close'); }
watch(() => props.open, sync, { flush: 'post' }); onMounted(sync);
onBeforeUnmount(() => { dialog.value?.close(); previousFocus?.focus(); });
</script>
<template>
  <Teleport to="body"><dialog ref="dialog" v-dialog-overlay="close" class="pf-dialog" :aria-labelledby="id" :aria-busy="busy">
    <div class="pf-dialog-inner"><header class="pf-dialog-header"><h2 :id="id">{{ title }}</h2><button class="icon-button" type="button" title="关闭弹窗" aria-label="关闭弹窗" :disabled="busy" @click="close"><AppIcon name="close" /></button></header><div class="pf-dialog-body"><slot /></div><footer v-if="$slots.footer" class="pf-dialog-footer"><slot name="footer" /></footer></div>
  </dialog></Teleport>
</template>
