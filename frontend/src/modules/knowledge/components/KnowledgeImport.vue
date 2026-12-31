<script setup lang="ts">
import { computed,onMounted,onUnmounted,ref,watch } from 'vue';
import { limits,upload,transcribe,type Attachment,type Limits } from '@/modules/chat/api/attachments.api';
import { transferFiles } from '@/modules/chat/composables/useAttachments';
import { notesApi } from '@/modules/notes/api/notes.api';
import { recordingApi } from '@/modules/recording/api/recording.api';
import { useProviderStore } from '@/modules/provider/stores/provider.store';
import { useRecordingStore } from '@/modules/recording/stores/recording.store';
import { readAudio } from '@/modules/recording/services/audio-storage.service';
import { knowledgeApi,textFile,type Source } from '../api/knowledge.api';
import { formatBytes,type KnowledgeBase } from '../types/knowledge.types';
const props=defineProps<{base:KnowledgeBase;paused?:boolean}>();
const emit=defineEmits<{change:[]}>();
const providers=useProviderStore(),recordings=useRecordingStore();
const config=ref<Limits>(),picker=ref<HTMLInputElement>(),busy=ref(false),status=ref(''),fail=ref(''),drag=ref(false);
const kind=ref(''),name=ref(''),text=ref(''),asr=ref(''),source=ref(''),offset=ref(0),choices=ref<{id:string;title:string}[]>([]);
watch(()=>providers.defaults.asr,v=>{asr.value ||= v||'';},{immediate:true});
const accept=computed(()=>config.value?.extensions.map(x=>'.'+x).join(','));
const pageSize=computed(()=>kind.value==='OCR'?10:30);
let request=0;
const controller=new AbortController();
onMounted(async()=>{
  try {
    const policy=await limits();
    if(!Array.isArray(policy?.extensions) || !policy.extensions.length ||
        !policy.extensions.every(ext=>typeof ext==='string' && ext.length>0) ||
        ![policy.count,policy.image,policy.audio,policy.document].every(n=>Number.isSafeInteger(n) && n>0)) {
      throw new Error('附件限制数据不完整，请刷新后重试。');
    }
    config.value=policy;
  } catch(e){fail.value=(e as Error).message;}
});
onUnmounted(()=>controller.abort());
async function choose(k:string,page=0) {
  const stamp=++request;
  source.value='';kind.value=k;offset.value=page;choices.value=[];fail.value='';status.value='';
  try {
    let rows:{id:string;title:string}[]=[];
    if(k==='NOTE') rows=(await notesApi.list({filter:'all',order:'updated',keyword:'',page:page+1})).items;
    if(k==='CLOUD') rows=await recordingApi.list(`limit=30&offset=${page*30}`);
    if(k==='OCR') rows=(await knowledgeApi.ocrRecords(page+1)).map(d=>({id:d.id,title:d.name}));
    if(k==='ATTACHMENT') rows=(await knowledgeApi.attachments(page*30)).map((a:Attachment)=>({id:a.id,title:`${a.name} · ${formatBytes(a.size)}`}));
    if(k==='RECORDING') rows=recordings.records;
    if(stamp===request)choices.value=rows;
  } catch(e) {if(stamp===request)fail.value=(e as Error).message;}
}
async function submit(files:File[]=[]) {
  if(busy.value || !config.value) return;
  busy.value=true;fail.value='';status.value='';
  const base=props.base.id,cap=config.value,uploaded:string[]=[];
  const meta:Source={};
  try {
    if(!files.length) {
      if(kind.value==='ATTACHMENT') {await knowledgeApi.attach(base,source.value,{sourceType:'ATTACHMENT'});status.value='已加入处理队列';emit('change');return;}
      if(kind.value==='TEXT') files=[textFile(name.value,text.value)];
      if(['NOTE','OCR','CLOUD'].includes(kind.value)) {
        if(kind.value==='CLOUD') await recordingApi.knowledge(source.value,base);
        else await knowledgeApi.importSnapshot(base,kind.value==='NOTE'?'notes':'ocr',source.value);
        status.value='快照已提交处理';kind.value='';source.value='';emit('change');return;
      }
      if(kind.value==='RECORDING') {
        const blob=await readAudio(source.value);if(!blob) throw new Error('本机没有该录音的原始文件');
        const ext=blob.type.includes('mp4')?'m4a':blob.type.includes('mpeg')?'mp3':blob.type.split('/')[1]?.split(';')[0];
        meta.name=recordings.records.find(r=>r.id===source.value)?.title;files=[new File([blob],`录音.${ext}`,{type:blob.type})];
      }
      meta.sourceType=kind.value;meta.sourceId=source.value||undefined;
    }
    if(files.length>cap.count) throw new Error(`一次最多添加 ${cap.count} 个文件`);
    let count=0;
    for(const file of files) {
      if(controller.signal.aborted) break;
      try {
        const ext=file.name.split('.').pop()?.toLowerCase()||'',audio=['wav','mp3','webm','m4a'].includes(ext);
        const max=audio?cap.audio:['jpg','jpeg','png','gif','webp'].includes(ext)?cap.image:cap.document;
        if(!cap.extensions.includes(ext)||!file.size||file.size>max) throw new Error(`格式不支持、文件为空或超过 ${formatBytes(max)}`);
        if(audio && (!asr.value || !confirm(`将 ${file.name} 交给所选转录服务，可能产生费用。继续？`))) throw new Error('请明确选择并确认转录模型');
        const a=await upload(file,controller.signal,n=>status.value=`${file.name} · ${n}%`);
        if(a.status==='AUDIO_PENDING') {status.value='正在转录…';await transcribe(a.id,asr.value);}
        uploaded.push(a.id);
      } catch(e) {fail.value+=`${file.name}：${(e as Error).message}\n`;}
    }
    if(controller.signal.aborted)return;
    if(uploaded.length>1) {
      count=(await knowledgeApi.batch(base,uploaded)).length;
      if(count<uploaded.length) fail.value+=`已跳过 ${uploaded.length-count} 份内容重复的资料。`;
    } else if(uploaded[0]) {await knowledgeApi.attach(base,uploaded[0],meta);count=1;}
    if(count)emit('change');
    status.value=`${count} 份资料已提交处理`;
    if(count) {name.value='';text.value='';kind.value='';}
  } catch(e) {fail.value=(e as Error).message;} finally {busy.value=false;}
}
function paste(e:ClipboardEvent) {
  if(props.paused||e.defaultPrevented||busy.value||!config.value)return;
  const files=transferFiles(e.clipboardData);
  if(files.length){e.preventDefault();void submit(files);}
  else if(Array.from(e.clipboardData?.items||[]).some(i=>i.kind==='file')) fail.value='无法读取剪贴板中的文件，请拖入或点击添加资料。';
}
onMounted(()=>document.addEventListener('paste',paste));
onUnmounted(()=>document.removeEventListener('paste',paste));
function pick(){if(picker.value?.files?.length){void submit([...picker.value.files]);picker.value.value='';}}
function drop(e:DragEvent){drag.value=false;const files=transferFiles(e.dataTransfer);if(files.length) void submit(files);}
defineExpose({drop});
</script>
<template>
  <div class="kb-import" :class="{drag}" @dragover.prevent="drag=true" @dragleave="drag=false" @drop.stop.prevent="drop">
    <input hidden ref="picker" type="file" :accept="accept" multiple @change="pick"/>
    <button class="knowledge-primary" :disabled="busy||!config" @click="picker?.click()">＋ 添加资料</button>
    <small>可拖入或粘贴文件，也可从下方导入</small>
    <small>识图、向量化和问答会将资料发送至已选模型服务商，可能收费。</small>
    <select :value="kind" aria-label="导入方式" :disabled="busy" @change="choose(($event.target as HTMLSelectElement).value)"><option value="">其他导入方式</option><option value="TEXT">手动输入</option><option value="NOTE">学习笔记</option><option value="CLOUD">云端录音转写与总结</option><option value="OCR">已保存的 OCR 结果</option><option value="ATTACHMENT">已有附件</option><option value="RECORDING">本机录音</option></select>
    <small v-if="['NOTE','OCR','CLOUD'].includes(kind)">仅导入当前快照，原内容更新后需重新导入。</small>
    <select v-if="providers.available('asr').length || kind==='RECORDING'" v-model="asr" aria-label="音频转录模型" :disabled="busy"><option value="">选择转录模型（音频）</option><option v-for="m in providers.available('asr')" :key="m.id" :value="m.id">{{m.displayName}}</option></select>
    <template v-if="kind==='TEXT'"><input v-model="name" maxlength="100" placeholder="资料名称"/><textarea v-model="text" rows="5" placeholder="输入或粘贴正文"/></template>
    <template v-else-if="kind"><select v-model="source" aria-label="选择资料"><option value="">{{choices.length?'选择资料':'暂无可导入资料'}}</option><option v-for="c in choices" :key="c.id" :value="c.id">{{c.title}}</option></select>
      <div v-if="kind!=='RECORDING'&&(offset||choices.length===pageSize)" class="kb-row"><button :disabled="busy||!offset" @click="choose(kind,offset-1)">上一页</button><button :disabled="busy||choices.length<pageSize" @click="choose(kind,offset+1)">下一页</button></div>
    </template>
    <button v-if="kind" class="knowledge-ghost" :disabled="busy || (kind==='TEXT'?!text.trim():!source)" @click="submit()">确认导入</button>
    <small v-if="status" role="status">{{status}}</small><p v-if="fail" role="alert">{{fail}}</p>
  </div>
</template>
