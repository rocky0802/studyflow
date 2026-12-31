<script setup lang="ts">
import { computed,onUnmounted,reactive,ref,watch } from 'vue';
import { apiDownload } from '@/shared/api/client';
import LearningPoints from '@/modules/settings/components/LearningPoints.vue';
import { path,type Attachment } from '../api/attachments.api';
import ImagePreview from './ImagePreview.vue';
import FileBadge from './FileBadge.vue';
const props=defineProps<{files:Attachment[]}>();
const emit=defineEmits<{reuse:[file:File];attach:[file:File]}>();
const preview=ref<InstanceType<typeof ImagePreview>>(),dialog=ref<HTMLDialogElement>();
const cache=reactive<Record<string,{src:string;file:File}>>({});
const errors=reactive<Record<string,string>>({}),busy=reactive<Record<string,boolean>>({});
const active=ref<Attachment>(),text=ref('');
const controller=new AbortController();
const images=computed(()=>props.files.filter(f=>f.mime.startsWith('image/')));
const documents=computed(()=>props.files.filter(f=>!f.mime.startsWith('image/')));
const pictures=computed(()=>images.value.flatMap(f=>cache[f.id]?[{src:cache[f.id].src,name:f.name}]:[]));
function supported(file:Attachment){return ['application/pdf','text/plain'].includes(file.mime)||file.mime.startsWith('audio/');}
async function open(f:Attachment,action:'load'|'download'|'preview'|'attach'){
  const id=f.id;
  if(busy[id])return;
  busy[id]=true;errors[id]='';
  try{
    if(!cache[id]){
      const blob=await apiDownload(`${path}/${id}/file`,controller.signal);
      if(controller.signal.aborted)return;
      const file=new File([blob],f.name,{type:f.mime});
      cache[id]={src:URL.createObjectURL(file),file};
    }
    const {src,file}=cache[id];
    if(action==='download'){const a=document.createElement('a');a.href=src;a.download=f.name;a.click();}
    if(action==='attach')emit('attach',file);
    if(action==='preview'){
      text.value=f.mime==='text/plain'?await file.slice(0,262144).text():'';
      active.value=f;dialog.value?.showModal();
    }
  }catch(e){errors[id]=e instanceof Error?e.message:'文件读取失败';}finally{busy[id]=false;}
}
watch(images,files=>files.forEach(f=>void open(f,'load')),{immediate:true});
onUnmounted(()=>{controller.abort();Object.values(cache).forEach(c=>URL.revokeObjectURL(c.src));});
</script>
<template>
  <div class="attachments">
    <div v-if="images.length" class="photo-grid">
      <figure v-for="f in images" :key="f.id">
        <button v-if="errors[f.id]" type="button" @click="open(f,'load')">{{errors[f.id]}} · 重试</button>
        <template v-else-if="cache[f.id]">
          <button type="button" class="photo" aria-label="预览上传图片" @click="preview?.show(cache[f.id].src)"><img :src="cache[f.id].src" :alt="f.name" @error="errors[f.id]='图片加载失败'"/></button>
          <button type="button" @click="emit('reuse',cache[f.id].file)">作为参考图</button><button type="button" @click="open(f,'download')">下载</button>
        </template><small v-else>图片加载中…</small>
      </figure>
    </div>
    <div v-for="f in documents" :key="f.id" class="card">
      <FileBadge :name="f.name"/>
      <div class="info"><strong :title="f.name">{{f.name}}</strong>
        <small>{{(f.size/1024).toFixed(1)}} KB · {{f.name.split('.').pop()?.toUpperCase()}}<template v-if="!supported(f)"> · 暂不支持预览</template></small>
        <small v-if="f.notice">{{f.notice}}</small>
        <div><button v-if="supported(f)" type="button" :disabled="busy[f.id]" @click="open(f,'preview')">{{f.mime.startsWith('audio/')?'播放':'预览'}}</button>
          <button type="button" :disabled="busy[f.id]" @click="open(f,'download')">下载</button>
          <button type="button" :disabled="busy[f.id]" @click="open(f,'attach')">再次引用</button></div>
        <small v-if="errors[f.id]" role="alert">{{errors[f.id]}}</small>
        <LearningPoints v-if="f.mime.startsWith('audio/')" kind="audio" :id="f.id" />
      </div>
    </div>
    <ImagePreview ref="preview" :pictures="pictures"/>
    <dialog ref="dialog" v-dialog-overlay aria-label="文件预览" @close="active=undefined;text=''">
      <template v-if="active"><header>{{active.name}}<button type="button" @click="dialog?.close()">关闭</button></header>
        <iframe v-if="active.mime==='application/pdf'" :src="cache[active.id].src" title="PDF 预览"/>
        <audio v-else-if="active.mime.startsWith('audio/')" controls :src="cache[active.id].src"/>
        <template v-else><small v-if="active.size>262144">仅预览前 256 KB</small><pre>{{text}}</pre></template>
      </template>
    </dialog>
  </div>
</template>
<style scoped>
.attachments{display:flex;flex-wrap:wrap;gap:8px;margin-block:4px 8px;max-width:100%;font-size:var(--font-size-sm)}.user .attachments{justify-content:flex-end}
.card{display:flex;align-items:center;gap:11px;border:1px solid var(--line);border-radius:14px;padding:10px 14px;background:var(--surface);width:min(278px,100%);min-width:0;box-sizing:border-box}
.info{display:grid;gap:3px;min-width:0}.info strong{white-space:nowrap;overflow:hidden;text-overflow:ellipsis;font-weight:550}small{color:var(--text-soft)}button{padding:2px 10px 2px 0;color:var(--text-brand);border:none;background:none;cursor:pointer;font-size:inherit}button:disabled{opacity:.55}
.photo-grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(min(155px,100%),1fr));width:min(560px,100%);gap:8px}figure{margin:0;min-width:0}.photo{display:block;cursor:zoom-in;padding:0}img{display:block;max-width:100%;max-height:300px;object-fit:contain;border-radius:12px}
dialog{margin:auto;max-width:94vw;max-height:88dvh;background:var(--surface);color:var(--text);border:0;border-radius:14px}dialog::backdrop{background:#10162499}header{display:flex;justify-content:space-between;gap:16px;margin-bottom:12px;overflow-wrap:anywhere}iframe{width:80vw;height:72dvh;border:0}pre{white-space:pre-wrap;overflow-wrap:anywhere;max-width:78vw;max-height:65dvh;overflow:auto}
</style>
