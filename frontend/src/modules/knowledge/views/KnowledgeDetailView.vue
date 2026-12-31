<script setup lang="ts">
import { computed,nextTick,onMounted,onUnmounted,ref,watch } from 'vue';
import { useRoute } from 'vue-router';
import AppIcon from '@/shared/components/AppIcon.vue';
import MarkdownRenderer from '@/shared/components/MarkdownRenderer.vue';
import { useReadingTimer, useTaskTimer } from '@/modules/dashboard/composables/useLearningSession';
import { useProviderStore } from '@/modules/provider/stores/provider.store';
import { knowledgeApi as api } from '../api/knowledge.api';
import { labels,formatBytes,formatDate,type KnowledgeBase,type KnowledgeDocument,type Chunk } from '../types/knowledge.types';
import KnowledgeSettings from '../components/KnowledgeSettings.vue';
import KnowledgeImport from '../components/KnowledgeImport.vue';
import KnowledgeAssistant from '../components/KnowledgeAssistant.vue';
import LearningPoints from '@/modules/settings/components/LearningPoints.vue';
import '../styles/knowledge.css';
import '../styles/workspace.css';
const route=useRoute(),providers=useProviderStore(),id=computed(()=>String(route.params.knowledgeId));
const base=ref<KnowledgeBase>(),docs=ref<KnowledgeDocument[]>([]),selected=ref<string[]>([]),current=ref<KnowledgeDocument>(),chunks=ref<Chunk[]>([]);
const markdownPreview = ref(false);
watch(() => current.value?.id, () => {
  const file = current.value;
  markdownPreview.value = !!file && (/^(md|markdown)$/i.test(file.fileType) || /^text\/markdown\b/i.test(file.mimeType));
});
const keyword=ref(''),status=ref(''),type=ref(''),error=ref(''),highlight=ref(''),page=ref(1),total=ref(0),position=ref(1),chunkTotal=ref(0);
const settings=ref(false),hidden=ref(false),wide=ref(false),tab=ref('files'),left=ref(284),right=ref(344),busy=ref(false);
const importer=ref<InstanceType<typeof KnowledgeImport>>();
const check=ref<Awaited<ReturnType<typeof api.checkIndex>>>();
const readingTimer = useReadingTimer();
const taskTimer = useTaskTimer();
const reading = computed(() => readingTimer?.active() ?? false);
const mobileLayout = window.matchMedia('(max-width: 900px)');
const mobilePreview = ref(mobileLayout.matches);
const canRead = computed(() => !!base.value && !!current.value && chunks.value.length > 0 && !settings.value
  && (mobilePreview.value ? tab.value === 'preview' : !wide.value));
function toggleReading() {
  if (reading.value) readingTimer?.stop();
  else readingTimer?.start(() => canRead.value);
}
function previewLayoutChanged(event: MediaQueryListEvent) { mobilePreview.value = event.matches; }
watch([canRead, mobilePreview, tab, hidden, wide, left, right, page, position, chunks, () => current.value?.id],
  () => readingTimer?.stop(), { flush: 'sync' });
const running=(d:KnowledgeDocument)=>!['CANCELLED','FAILED','READY','PARSED'].includes(d.status);
let generation=0,previewGen=0,timer:number,debounce:number;
function fail(e:unknown){error.value=e instanceof Error?e.message:'请求失败，请重试';}
async function load(reset=false) {
  if(reset) page.value=1;
  const stamp=++generation;
  try {
    const [b,data]=await Promise.all([api.get(id.value),api.documents(id.value,{page:String(page.value),keyword:keyword.value,type:type.value,status:status.value})]);
    if(stamp!==generation)return;
    base.value=b;docs.value=data.items;total.value=data.total;
    if(page.value>1&&!docs.value.length){page.value--;void load();return;}
    const updated=docs.value.find(d=>d.id===current.value?.id);
    if(updated && (updated.indexVersion!==current.value?.indexVersion || updated.chunkCount!==current.value?.chunkCount)) await preview(updated,1,'',false);
    else if(updated) current.value=updated;
    else if(!current.value&&docs.value[0]&&!route.query.doc) await preview(docs.value[0],1,'',false);
  } catch(e){if(stamp===generation)fail(e);}
}
async function preview(file:KnowledgeDocument,p=1,mark='',activate=true){
  const stamp=++previewGen;current.value=file;position.value=p;highlight.value=mark;chunks.value=[];chunkTotal.value=0;
  if(activate) {tab.value='preview';wide.value=false;}
  try {
    const data=await api.chunks(file.id,p);if(stamp!==previewGen)return;
    chunks.value=data.items;chunkTotal.value=data.total;
    if(mark){await nextTick();const element=document.getElementById('kb-'+mark);if(element)element.scrollIntoView({block:'center'});else error.value='该引用已失效，资料可能已重新索引';}
  } catch(e){if(stamp===previewGen) fail(e);}
}
async function locate(){
  if(!route.query.doc)return;
  try {
    const file=await api.document(String(route.query.doc));if(file.knowledgeBaseId!==id.value)return;
    await preview(file,Math.floor((Number(route.query.position)||0)/20)+1,String(route.query.chunk||''));
  } catch(e){fail(e);}
}
watch(id,()=>{base.value=undefined;selected.value=[];current.value=undefined;error.value='';previewGen++;void load(true).then(locate);},{immediate:true});
watch(()=>route.query,locate);
watch([keyword,status,type],()=>{window.clearTimeout(debounce);debounce=window.setTimeout(()=>void load(true),200);});
onMounted(()=>{mobileLayout.addEventListener('change', previewLayoutChanged);void providers.initialize();timer=window.setInterval(()=>{if(!document.hidden && (docs.value.some(running)||current.value&&running(current.value))) void load();},2600);});
onUnmounted(()=>{readingTimer?.stop();mobileLayout.removeEventListener('change', previewLayoutChanged);window.clearInterval(timer);window.clearTimeout(debounce);generation++;previewGen++;});
async function act(action:string,d:KnowledgeDocument){
  if(busy.value)return;busy.value=true;error.value='';
  try {
    if(action==='scan'&&!confirm('将逐页发送 PDF（限 20 页）给视觉模型，替换原有分块并重建索引，可能按页收费。继续吗？'))return;
    if(action==='check'){check.value=undefined;check.value=await api.checkIndex(d.id);return;}
    if(action==='rename'){const name=prompt('资料名称',d.name)?.trim();if(name)await api.rename(d.id,name);}
    else if(action==='download') {
      const url=URL.createObjectURL(await api.download(d.id));const a=document.createElement('a');a.href=url;a.download=d.name.includes('.')?d.name:`${d.name}.${d.fileType}`;a.click();window.setTimeout(()=>URL.revokeObjectURL(url),15000);return;
    } else await api.action(d,action);
    await load();
  }catch(e){fail(e);}finally{busy.value=false;}
}
async function remove(ids:string[]){
  if(busy.value||!confirm(`确定删除这 ${ids.length} 份资料及索引？`))return;
  busy.value=true;error.value='';
  try {for(const key of [...ids]){await api.removeDocument(key);selected.value=selected.value.filter(s=>s!==key);if(current.value?.id===key){previewGen++;current.value=undefined;chunks.value=[];}}}
  catch(e){fail(e);} finally{busy.value=false;await load();}
}
</script>
<template>
  <div class="knowledge-detail-page" @dragover.prevent @drop.prevent="!settings&&importer?.drop($event)">
    <header class="knowledge-detail-header"><RouterLink class="knowledge-back" to="/knowledge" aria-label="返回知识库"><AppIcon name="arrow"/></RouterLink>
      <div class="knowledge-detail-title"><h2>{{base?.name||'知识库'}}</h2><small v-if="base">{{base.readyDocumentCount}} / {{base.documentCount}} 已索引</small></div>
      <button class="knowledge-icon-button" aria-label="刷新" @click="error='';load()"><AppIcon name="refresh"/></button>
      <button class="knowledge-icon-button" aria-label="知识库设置" @click="settings=true"><AppIcon name="settings"/></button>
    </header>
    <div v-if="error" role="alert" class="knowledge-alert">{{error}}<button @click="error='';load()">重试</button></div>
    <template v-if="base">
      <div class="kb-nav"><div class="kb-desktop"><button @click="hidden=!hidden">{{hidden?'展开':'收起'}}资料</button><input type="range" min="235" max="385" aria-label="资料栏宽度" v-model.number="left"/>
        <input type="range" min="285" max="530" aria-label="助手栏宽度" v-model.number="right"/><button @click="wide=!wide">{{wide?'还原布局':'展开助手'}}</button></div>
        <div class="kb-mobile"><button v-for="(name,key) in {files:'学习资料',preview:'内容预览',chat:'知识助手'}" :key="key" :class="{chosen:tab===key}" @click="tab=key">{{name}}</button></div>
      </div>
      <div class="kb-space" :class="[tab,{hiddenFiles:hidden,wide}]" :style="{'--kb-left':hidden?'0px':left+'px','--kb-right':wide?'minmax(0,1fr)':right+'px'}">
        <aside class="kb-files">
          <div class="kb-row"><strong>学习资料 · {{total}}</strong><button v-if="selected.length" @click="remove(selected)">删除所选 ({{selected.length}})</button></div>
          <p v-if="!base.embeddingModelId">解析后可用关键词检索。语义检索需先<button @click="settings=true">选择 Embedding</button> 或 <RouterLink to="/providers">配置模型</RouterLink></p>
          <KnowledgeImport :key="base.id" ref="importer" :base="base" :paused="settings||hidden" @change="load(true)"/>
          <input type="search" placeholder="搜索资料" v-model="keyword"/>
          <div class="kb-row"><input placeholder="格式，如 pdf" v-model.trim="type" aria-label="格式"/><select v-model="status" aria-label="状态"><option value="">全部状态</option><option v-for="(v,s) in labels" :key="s" :value="s">{{v}}</option></select></div>
          <button v-if="selected.length" @click="selected=[]">清除选择，使用全库</button>
          <article v-for="d in docs" :key="d.id" class="kb-file" :class="{chosen:current?.id===d.id}">
            <input type="checkbox" :value="d.id" v-model="selected" :aria-label="'选择 '+d.name"/>
            <button @click="preview(d)">{{d.name}}<small>{{labels[d.status]}} · {{formatBytes(d.size)}}</small><progress v-if="running(d)" :value="d.progress" max="100"/></button>
          </article><p v-if="!docs.length">暂无符合条件的资料</p>
          <nav v-if="total>30" class="kb-pager"><button :disabled="page===1" @click="page--;load()">上一页</button>{{page}}<button :disabled="page*30>=total" @click="page++;load()">下一页</button></nav>
        </aside>
        <section class="kb-preview">
          <template v-if="current">
            <small>{{current.fileType.toUpperCase()}} · {{formatDate(current.updatedAt)}} · {{labels[current.status]}}</small><h2>{{current.name}}</h2>
            <div class="kb-row"><button @click="act('download',current)">下载</button><button @click="act('rename',current)">重命名</button>
              <button v-if="running(current)" @click="act('cancel',current)">取消任务</button>
              <template v-else><button @click="act('reparse',current)">重新解析</button><button @click="act('reindex',current)">重新索引</button>
                <button v-if="current.fileType==='pdf'" @click="act('scan',current)">扫描件识别</button></template>
              <button v-if="current.status==='READY'" :disabled="busy" @click="act('check',current)">检查索引</button>
              <button @click="remove([current.id])">删除</button></div>
            <p v-if="check && check.indexVersion===current.indexVersion" role="status">{{check.consistent?'索引数量一致':'索引数量异常，请重建'}} · 预计 {{check.expected}} / 分块 {{check.stored}} / 向量 {{check.vectors}}</p>
            <p v-if="current.notice">{{current.notice}}</p><p v-if="current.errorMessage" role="alert">{{current.errorMessage}} <button @click="act('retry',current)">重试</button></p>
            <LearningPoints :key="current.id + ':' + current.indexVersion" kind="document" :id="current.id" />
            <div class="kb-row">
              <small>原文分块 · {{chunkTotal}} 段 {{current.dimension?` · ${current.dimension} 维`:''}}</small>
              <button v-if="chunks.length" type="button" class="kb-preview-toggle" @click="markdownPreview=!markdownPreview">
                {{ markdownPreview ? '查看原文' : 'Markdown 预览' }}
              </button>
              <small v-if="taskTimer?.activeId()" role="status">有效学习计时中，阅读时长计入当前任务</small>
              <button v-else-if="readingTimer && canRead" type="button" data-learning-control :aria-pressed="reading"
                title="仅在原文预览保持前台聚焦时计时，最长 15 分钟" @click="toggleReading">
                {{ reading ? '结束阅读计时' : '开始阅读计时' }}
              </button>
            </div>
            <article v-for="c in chunks" :id="'kb-'+c.id" :key="c.id" :class="{highlight:highlight===c.id}">
              <small>#{{c.chunkIndex+1}} {{c.pageNumber?`· 第 ${c.pageNumber} 页`:''}} {{markdownPreview ? c.section?.replace(/^#{1,6}\s+/, '') : c.section}} {{c.tokenCount!=null?`· ${c.tokenCount} 词元`:''}}</small>
              <MarkdownRenderer v-if="markdownPreview" :content="c.content" math />
              <p v-else>{{c.content}}</p>
            </article>
            <nav v-if="chunkTotal>20" class="kb-pager"><button :disabled="position===1" @click="preview(current,position-1)">上一页</button>{{position}} / {{Math.ceil(chunkTotal/20)}}<button :disabled="position*20>=chunkTotal" @click="preview(current,position+1)">下一页</button></nav>
          </template>
          <div v-else class="knowledge-empty"><AppIcon name="book" :size="32"/><h3>在这里阅读原文</h3><p>选择资料预览分块，或点击回答中的来源定位依据。</p></div>
        </section>
        <aside class="kb-assistant"><KnowledgeAssistant :key="base.id" :base="base" :selected="selected"/></aside>
      </div>
      <KnowledgeSettings v-if="settings" :base="base" @close="settings=false" @saved="settings=false;load()"/>
    </template><p v-else-if="!error">正在加载资料…</p>
  </div>
</template>
