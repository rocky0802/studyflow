<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue';
import { apiDownload } from '@/shared/api/client';
import { imageApi, type ImageTask, type GeneratedFile } from '../api/images.api';
const props=defineProps<{ taskId:string; test?:boolean; canEdit?:boolean }>();
const emit=defineEmits<{ reuse:[task:ImageTask, file?:File]; reference:[file:File]; done:[] }>();
const task=ref<ImageTask>();
const pictures=ref<Array<GeneratedFile & {src:string; file:File}>>([]);
const pending=computed(()=>!task.value || ['PENDING','RUNNING'].includes(task.value.status));
const error=ref('');
const seconds=ref(0);
let timer:number|undefined, version=0;
import ImagePreview from './ImagePreview.vue';
const preview=ref<InstanceType<typeof ImagePreview>>();
function release() { pictures.value.forEach(p=>URL.revokeObjectURL(p.src));pictures.value=[]; }
async function update(cancel=false) {
  const current=++version;
  window.clearTimeout(timer);error.value='';
  try {
    const row=await (cancel ? imageApi.cancel(props.taskId) : imageApi.get(props.taskId));
    if(current!==version) return;
    task.value=row;
    if(pending.value) {
      seconds.value=Math.max(0,Math.floor((Date.now()-Date.parse(row.createdAt))/1000));
      timer=window.setTimeout(()=>update(),2000);return;
    }
    emit('done');release();
    for(const picture of row.images) {
      const blob=await apiDownload(picture.url);
      if(current!==version) return;
      const file=new File([blob],`${picture.id}.${picture.mime.split('/')[1]}`,{type:picture.mime});
      pictures.value.push({...picture,src:URL.createObjectURL(file),file});
    }
  } catch(e) { if(current===version) error.value=e instanceof Error ? e.message : '读取图片任务失败'; }
}
onMounted(()=>update());
onUnmounted(()=>{ version++;window.clearTimeout(timer);release(); });
</script>
<template>
  <section class="task-result">
    <p v-if="error" role="alert">{{ error }} <button type="button" @click="update()">重新查询</button></p>
    <div v-else-if="pending" role="status">
      {{ !task ? '读取任务中' : task.status==='PENDING' ? '等待执行' : task.protocol==='OPENAI_IMAGE_EDITS' ? '正在编辑图片' : '正在生成图片' }} · 已等待 {{ seconds }} 秒
      <button v-if="task" type="button" @click="update(true)">取消等待</button>
      <small>取消本地等待不代表上游停止或退费。</small>
    </div>
    <template v-if="task && !pending">
      <p v-if="task.errorMessage" role="alert">{{ task.errorCode }} · {{ task.errorMessage }}</p>
      <small v-if="test">{{ task.endpoint }} · {{ task.latencyMs }} ms</small>
      <div class="pictures">
        <div v-for="p in task.images.slice(pictures.length)" v-show="!error" :key="`loading-${p.id}`" class="picture-placeholder" :style="{aspectRatio:`${p.width}/${p.height}`}" role="status">正在加载图片…</div>
        <figure v-for="p in pictures" :key="p.id">
          <button type="button" class="thumbnail" aria-label="预览图片" @click="preview?.show(p.src)"><img :src="p.src" :width="p.width" :height="p.height" style="height:auto" :alt="task.prompt" @error="error='图片加载失败'" /></button>
          <figcaption>{{ p.width }} × {{ p.height }} <a :href="p.src" :download="p.file.name">下载</a>
            <button v-if="canEdit" type="button" @click="emit('reuse',task,p.file)">继续编辑</button>
            <button v-if="!test" type="button" @click="emit('reference',p.file)">作为参考图</button>
          </figcaption>
        </figure>
      </div>
      <button v-if="!test" type="button" @click="emit('reuse',task)">复用参数重新生成</button>
    </template>
    <ImagePreview ref="preview" :pictures="pictures.map(p=>({src:p.src,name:p.file.name}))" />
  </section>
</template>
<style scoped>
.picture-placeholder{order:1;display:grid;place-items:center;width:min(320px,100%);border-radius:12px;background:var(--surface-muted);color:var(--text-soft)}
.task-result .pictures{width:100%;min-width:0}.pictures figure .thumbnail{width:100%}
.task-result{display:grid;gap:10px;justify-items:start;min-width:0;overflow-wrap:anywhere}.task-result small{display:block;color:var(--text-soft)}.pictures{display:flex;gap:12px;flex-wrap:wrap}.pictures figure{margin:0;max-width:min(320px,100%)}.pictures img{display:block;width:100%;border-radius:12px}.task-result button,.task-result a{color:var(--text-brand);border:0;background:none;cursor:pointer;text-decoration:none;padding:5px}.task-result .thumbnail{display:block;padding:0;cursor:zoom-in}.task-result dialog{max-width:96vw;border:0;background:var(--surface);border-radius:12px;margin:auto}.task-result dialog::backdrop{background:#101624bb}.task-result dialog img{display:block;max-width:88vw;max-height:80vh;object-fit:contain}
</style>
