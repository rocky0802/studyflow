<script setup lang="ts">
import { onMounted, ref, useId } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';

const props = defineProps<{ title: string; busy?: boolean; dirty?: boolean }>();
const emit = defineEmits<{ close: [] }>();
const root = ref<HTMLDialogElement>();
const heading = useId();
const onBackdrop = ref(false);
function requestClose() {
  if (!props.busy && (!props.dirty || window.confirm('有未保存的更改，确定关闭？'))) emit('close');
}
onMounted(() => root.value?.showModal());
</script>

<template>
  <dialog ref="root" class="learn-dialog" :aria-labelledby="heading" @cancel.prevent="requestClose"
    @pointerdown="onBackdrop = $event.target === root" @click.self="onBackdrop && requestClose()">
    <div class="learn-dialog-inner">
      <header class="learn-row learn-between"><h2 :id="heading">{{ title }}</h2>
        <button type="button" class="learn-button" aria-label="关闭" :disabled="busy" @click="requestClose"><AppIcon name="close" :size="18" /></button>
      </header>
      <slot :close="requestClose" />
    </div>
  </dialog>
</template>
