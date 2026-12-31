<script setup lang="ts">
import { computed,ref,watch } from 'vue';
import FileBadge from './FileBadge.vue';
import ImagePreview from './ImagePreview.vue';
import { useProviderStore } from '@/modules/provider/stores/provider.store';
import AppIcon from '@/shared/components/AppIcon.vue';
import type { DraftFile } from '../composables/useAttachments';
import type { ModelConfig } from '@/modules/provider/types/provider.types';
import { path,transcribe } from '../api/attachments.api';
import { apiDownload } from '@/shared/api/client';
const props=defineProps<{ items:DraftFile[]; audioModels:ModelConfig[]; disabled:boolean }>();
const emit=defineEmits<{ remove:[file:DraftFile]; retry:[file:DraftFile]; add:[files:File[]]; dictate:[file:DraftFile];revise:[] }>();
const pages=ref<Record<string,number>>({});
async function extract(item:DraftFile) {
  const page=pages.value[item.id] || 1;
  const previous=item.status;item.status='PARSING';
  try {
    const blob=await apiDownload(`${path}/${item.id}/pages/${page}`,AbortSignal.timeout(45000));
    if(item.controller.signal.aborted) return;
    emit('add',[new File([blob],`第${page}页-${item.name.slice(0,100)}.png`,{type:'image/png'})]);
    item.notice=previous==='FAILED'?'已添加页面图片，移除原 PDF 后选择视觉模型发送。':'已添加页面图片，请选择视觉模型发送。';
  } catch(e) {item.notice=e instanceof Error?e.message:'提取页面失败';}
  finally {item.status=previous;}
}
const labels={PENDING:'等待上传',UPLOADING:'上传中',UPLOADED:'上传成功',PARSING:'解析中',AUDIO_PENDING:'待转录',READY:'已就绪',FAILED:'处理失败',UNSUPPORTED:'不支持解析'};
const preview=ref<InstanceType<typeof ImagePreview>>();
const pictures=computed(()=>props.items.flatMap(i=>i.src?[{src:i.src,name:i.name}]:[]));
const model=ref('');
const providers=useProviderStore();
watch(()=>providers.defaults.asr,v=>{model.value ||= v||'';},{immediate:true});
async function convert(item:DraftFile) {
  if(!model.value || item.status!=='AUDIO_PENDING') return;
  item.status='PARSING';item.notice='正在转录';
  try {item.transcript=await transcribe(item.id,model.value);item.notice='转录完成，可提问';}
  catch(e) {item.notice=e instanceof Error?e.message:'转录失败';}
  finally {item.status=item.transcript?'READY':'AUDIO_PENDING';}
}
</script>
<template>
  <div v-if="items.length" class="chat-files" aria-live="polite">
    <div v-for="item in items" :key="item.key" class="chat-file" :class="{failed:item.status==='FAILED'}">
      <button v-if="item.src" type="button" aria-label="预览附件" @click="preview?.show(item.src)"><img :src="item.src" :alt="item.name" @error="item.notice='图片预览失败'" /></button>
      <FileBadge v-else :name="item.name" />
      <div class="file-info"><strong :title="item.name">{{ item.mask?'遮罩 · ':'' }}{{ item.name }}</strong>
        <small>{{ (item.size/1024).toFixed(1) }} KB · {{ labels[item.status] }} {{ item.status==='UPLOADING'?`${item.progress}%`:'' }}</small>
        <small v-if="item.notice">{{ item.notice }}</small>
        <button v-if="items.length===1 && item.status==='READY' && !item.src && !item.mime.startsWith('audio/')" type="button" :disabled="disabled" @click="emit('revise')">返回修改版附件{{item.mime==='text/plain'?'':'（提取文字版）'}}</button>
        <div v-if="item.id && item.mime==='application/pdf' && ['READY','FAILED'].includes(item.status)" class="page-tools">
          <input v-model.number="pages[item.id]" type="number" min="1" max="10000" placeholder="1" aria-label="PDF 页码" />
          <button type="button" :disabled="disabled" @click="extract(item)">添加该页图片</button>
        </div>
        <details v-if="item.transcript"><summary>查看转录</summary>{{ item.transcript }}</details>
        <button v-if="item.transcript" type="button" :disabled="disabled" @click="emit('dictate',item)">转为输入文字</button>
        <template v-if="item.status==='AUDIO_PENDING'">
          <template v-if="audioModels.length">
            <select v-model="model" aria-label="选择转录模型"><option value="">选择转录模型</option><option v-for="m in audioModels" :key="m.id" :value="m.id">{{ m.displayName }}</option></select>
            <button type="button" :disabled="!model || disabled" @click="convert(item)">转录（可能收费）</button>
          </template><small v-else>请先在模型服务配置语音转录模型</small>
        </template>
      </div>
      <button v-if="item.status==='FAILED'" type="button" :disabled="disabled" @click="$emit('retry',item)">重试</button>
      <button type="button" :disabled="disabled" :aria-label="`移除 ${item.name}`" @click="$emit('remove',item)"><AppIcon name="close" :size="15" /></button>
    </div>
    <ImagePreview ref="preview" :pictures="pictures" />
  </div>
</template>
<style scoped>
.page-tools{display:flex;gap:5px}.page-tools input{width:55px;border:1px solid var(--line);background:var(--surface);color:inherit;border-radius:5px}
.chat-files{display:flex;flex-wrap:wrap;gap:8px;max-height:min(22dvh,180px);overflow:auto;margin:0 0 10px}
.chat-file{display:flex;gap:8px;align-items:center;min-width:0;max-width:min(100%,310px);background:var(--surface-muted);padding:7px 9px;border:1px solid var(--line);border-radius:12px;color:var(--text-brand);font-size:var(--font-size-sm)}
.file-info{display:grid;min-width:0;gap:3px;overflow-wrap:anywhere;color:var(--text)}.file-info strong{white-space:nowrap;overflow:hidden;text-overflow:ellipsis;font-weight:500}.file-info small{color:var(--text-soft)}.failed small{color:var(--danger,#d45858)}
.chat-files button{display:flex;align-items:center;border:0;padding:2px;background:none;color:var(--text-brand);cursor:pointer}.chat-files button:disabled{opacity:.5}.chat-files select{max-width:100%;color:inherit;background:var(--surface);border:1px solid var(--line);border-radius:6px}
.chat-file img{width:48px;height:48px;object-fit:cover;border-radius:8px;cursor:zoom-in}dialog{margin:auto;border:0;background:var(--surface);border-radius:16px}dialog img{max-width:80vw;max-height:80dvh}dialog::backdrop{background:#10162488}
</style>
