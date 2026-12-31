<script setup lang="ts">
import { ref } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import type { ModelConfig } from '../types/provider.types';
import { supports } from '../utils/routing';
import { imageApi, type References } from '@/modules/chat/api/images.api';
import ImageReferences from '@/modules/chat/components/ImageReferences.vue';
import ImageTaskResult from '@/modules/chat/components/ImageTaskResult.vue';
import { useProviderStore } from '../stores/provider.store';
const props=defineProps<{ model:ModelConfig }>();
const emit=defineEmits<{close:[]}>();
const store=useProviderStore();
const edit=ref(props.model.routing?.defaultProtocol==='OPENAI_IMAGE_EDITS');
const refs=ref<References>({files:[]});
const prompt=ref('');const confirmed=ref(false);const taskId=ref('');const busy=ref(false);const error=ref('');
async function submit() {
  if(busy.value || !confirmed.value || taskId.value) return;
  busy.value=true;error.value='';
  try {
    const routing=props.model.routing;
    const count=routing && ('n' in routing.defaultParameters || routing.capabilities.includes('IMAGE_COUNT'));
    const row=await imageApi.submit({modelConfigId:props.model.id,prompt:prompt.value,parameters:count?{n:1}:{},testRequest:true,confirmed:true},edit.value?refs.value:undefined);
    taskId.value=row.id;
  } catch(e) { error.value=e instanceof Error?e.message:'提交失败'; }
  finally { busy.value=false;confirmed.value=false; }
}
</script>
<template>
  <div v-overlay="() => { if (!busy) emit('close'); }" class="provider-modal-backdrop">
    <form class="provider-dialog" role="dialog" aria-modal="true" @submit.prevent="submit">
      <header class="dialog-header"><h2>图片推理测试 · {{ model.displayName }}</h2><button type="button" class="dialog-close" aria-label="关闭" :disabled="busy" @click="emit('close')"><AppIcon name="close" :size="18" /></button></header>
      <div class="dialog-form">
        <ImageTaskResult v-if="taskId" :task-id="taskId" test @done="store.initialize()" />
        <template v-else>
          <select v-model="edit" aria-label="测试协议" @change="confirmed=false"><option v-if="supports(model,'generate')" :value="false">生成图片</option><option v-if="supports(model,'edit')" :value="true">编辑图片</option></select>
          <label>测试提示词<input v-model="prompt" required maxlength="8000" /></label>
          <ImageReferences v-if="edit" v-model="refs" :max="model.routing?.maxReferences || 1" />
          <label class="checkbox-line"><input v-model="confirmed" type="checkbox" />我确认向当前供应商提交一次真实图片推理，可能产生费用。</label>
          <p v-if="error" role="alert">{{ error }}</p>
          <button class="primary-button" :disabled="busy || !confirmed || !prompt.trim() || (edit && !refs.files.length)">提交测试</button>
        </template>
      </div>
    </form>
  </div>
</template>
