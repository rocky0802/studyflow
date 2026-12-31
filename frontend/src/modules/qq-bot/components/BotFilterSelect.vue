<script setup lang="ts">
import { computed, nextTick, ref, useId } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
const props = defineProps<{ label: string; options: Record<string, string> }>();
const value = defineModel<string>();
const root = ref<HTMLElement>(); const button = ref<HTMLButtonElement>();
const open = ref(false); const id = useId();
const choices = computed(() => ({ '': props.label, ...props.options }));
function close() { open.value = false; button.value?.focus(); }
async function move(step: number) {
  open.value = true; await nextTick();
  const options = Array.from(root.value?.querySelectorAll<HTMLButtonElement>('[role=option]') ?? []);
  const current = options.indexOf(document.activeElement as HTMLButtonElement);
  options[current < 0 ? (step > 0 ? 0 : options.length - 1) : (current + step + options.length) % options.length]?.focus();
}
</script>
<template>
  <div ref="root" class="bot-select" @focusout="e => { if (!root?.contains(e.relatedTarget as Node)) open = false; }"
    @keydown.esc="close" @keydown.down.prevent="move(1)" @keydown.up.prevent="move(-1)">
    <button ref="button" class="button-secondary" type="button" aria-haspopup="listbox" :aria-expanded="open" :aria-controls="id" :aria-label="label" @click="open = !open">
      <span>{{ value ? options[value] || value : label }}</span><AppIcon name="chevron" :size="14" />
    </button>
    <div v-if="open" :id="id" role="listbox" :aria-label="label">
      <button v-for="(name,key) in choices" :key="key" role="option" type="button" :aria-selected="(value || '') === key" @click="value = String(key); close()">{{ name }}</button>
    </div>
  </div>
</template>
