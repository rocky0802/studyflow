<script setup lang="ts">
import { computed,ref,onUnmounted,nextTick,watch,onMounted } from 'vue';
import { ApiError } from '@/shared/api/client';
import MarkdownRenderer from '@/shared/components/MarkdownRenderer.vue';
import { useProviderStore } from '@/modules/provider/stores/provider.store';
import { chatApi,streamResponse,type ServerMessage } from '@/modules/chat/api/chat.api';
import { storageKeys } from '@/shared/constants/storageKeys';
import { notesApi } from '@/modules/notes/api/notes.api';
import { knowledgeApi } from '../api/knowledge.api';
import type { KnowledgeBase,RetrievalResult } from '../types/knowledge.types';
import KnowledgeSources from './KnowledgeSources.vue';
const props=defineProps<{base:KnowledgeBase;selected:string[]}>();
const providers=useProviderStore(),models=computed(()=>providers.available('chat'));
const model=ref(props.base.chatModelId||''),conversation=ref(''),messages=ref<ServerMessage[]>([]),body=ref<HTMLElement>();
const debug=ref(false),busy=ref(false),general=ref(false),question=ref(''),error=ref(''),notice=ref('');
const k=ref(props.base.topK),threshold=ref<number|null>(props.base.similarityThreshold),strategy=ref(props.base.strategy);
const result=ref<RetrievalResult>(),pageNumber=ref<number>(),section=ref('');
const modes:Record<string,string>={KEYWORD:'关键词',VECTOR:'向量',HYBRID:'混合'};
const prompts=['总结所选资料并比较异同','梳理重点难点与术语','生成复习计划与提纲','生成练习题、答案和来源','分析错题与易错点','分析论文方法与局限'];
const key='studyflow.knowledge.chat.'+props.base.id;
let controller:AbortController|undefined;
watch(()=>props.base.chatModelId,v=>model.value=v||providers.defaults.chat||'');
watch(()=>providers.defaults.chat,v=>{model.value ||= v||'';},{immediate:true});
watch(()=>props.base.topK,v=>k.value=v);
watch(()=>props.base.similarityThreshold,v=>threshold.value=v);
watch(()=>props.base.strategy,v=>strategy.value=v);
onMounted(async()=>{
  const id=sessionStorage.getItem(key);if(!id)return;
  try {const history=await chatApi.messages(id);if(!conversation.value){messages.value=history.items;conversation.value=id;scroll();}}
  catch(e) {if(e instanceof ApiError && e.status===404) sessionStorage.removeItem(key);else error.value=(e as Error).message;}
});
onUnmounted(()=>controller?.abort());
function scroll(){void nextTick(()=>{if(body.value) body.value.scrollTop=body.value.scrollHeight;});}
function reset(){messages.value=[];conversation.value='';sessionStorage.removeItem(key);notice.value='';error.value='';}
async function save(m:ServerMessage){
  try {
    const refs=m.citations?.map((c,i)=>`[${i+1}] ${c.documentName} · ${c.pageNumber?`第 ${c.pageNumber} 页`:c.section||`片段 ${c.chunkIndex+1}`}`).join('\n')||'';
    await notesApi.create({title:props.base.name+' · 知识问答',content:m.content+'\n\n'+refs,sourceType:'KNOWLEDGE_BASE',sourceId:props.base.id,folderId:null,tags:[]});notice.value='已保存至学习笔记';
  }catch(e){error.value=(e as Error).message;}
}
async function ask() {
  const content=question.value.trim();if(!content||busy.value)return;
  busy.value=true;error.value='';notice.value='';result.value=undefined;
  const id=props.base.id,documentIds=[...props.selected];
  try {
    if(debug.value) {
      result.value=await knowledgeApi.retrieve(id,{question:content,documentIds,topK:k.value,
        threshold:typeof threshold.value==='number'&&strategy.value!=='KEYWORD'?threshold.value:null,strategy:strategy.value,
        pageNumber:typeof pageNumber.value==='number'?pageNumber.value:null,section:section.value.trim()||null});return;
    }
    if(!model.value) throw new Error('请先选择聊天模型');
    if(!conversation.value) {conversation.value=(await chatApi.create(model.value)).id;sessionStorage.setItem(key,conversation.value);}
    controller=new AbortController();
    await streamResponse(`/knowledge-bases/${id}/chat`,{conversationId:conversation.value,content,modelConfigId:model.value,knowledge:{baseIds:[id],documentIds,allowGeneral:general.value}},localStorage.getItem(storageKeys.accessToken)||'',controller.signal,(event,data)=>{
      if(event==='start') {
        question.value='';messages.value.push({id:data.userMessageId!,role:'user',content,status:'completed'},{id:data.messageId!,role:'assistant',content:'',status:'generating',citations:data.citations});
        if(!data.citations?.length) notice.value='未召回资料，本轮使用通用知识';
      }
      const last=messages.value.at(-1);if(!last)return;
      if(event==='delta') last.content+=data.content||'';
      if(event==='done') last.status='completed';
      if(event==='error'||event==='stopped') {last.status='failed';error.value=data.message||'回答已中断';}
      scroll();
    });
  } catch(e) {
    error.value=(e as Error).message;
    const last=messages.value.at(-1);
    if(last?.status==='generating'){last.status='failed';last.errorMessage=error.value;}
  } finally {busy.value=false;}
}
</script>
<template>
  <div class="kb-row"><button :class="{chosen:!debug}" :disabled="busy" @click="debug=false">知识问答</button><button :class="{chosen:debug}" :disabled="busy" @click="debug=true">检索测试</button><button v-if="!debug" :disabled="busy" @click="reset">新对话</button></div>
  <select v-if="!debug" aria-label="聊天模型" v-model="model" :disabled="busy"><option value="">选择聊天模型</option><option v-for="m in models" :key="m.id" :value="m.id">{{m.displayName}}</option></select>
  <div v-else class="kb-options"><label>Top K<input type="number" v-model.number="k" min="1" max="20"/></label><label v-if="strategy!=='KEYWORD'">余弦阈值<input type="number" v-model.number="threshold" min="-1" max="1" step="any" placeholder="默认"/></label><select v-model="strategy" aria-label="检索策略"><option v-for="(label,key) in modes" :key="key" :value="key">{{label}}</option></select>
    <label>页码<input type="number" min="1" v-model.number="pageNumber" placeholder="不限"/></label><label>章节<input maxlength="200" v-model="section" placeholder="完整标题"/></label></div>
  <small>{{selected.length?`限定 ${selected.length} 份所选资料`:(debug?strategy:base.strategy)==='KEYWORD'?'全部已分块资料':`全部已索引资料 · ${base.readyDocumentCount} 份`}} {{base.rerankModelId?'· 启用模型重排':''}}</small>
  <div class="kb-feed" ref="body">
    <template v-if="debug"><p v-if="result">{{modes[result.strategies[base.id]!]}} · {{result.citations.length}} 条召回 · {{result.latencyMs}} ms</p><KnowledgeSources :items="result?.citations" debug/></template>
    <template v-else>
      <div v-if="!messages.length" class="kb-hints"><strong>从一个问题开始</strong><button v-for="p in prompts" :key="p" @click="question=p">{{p}}</button></div>
      <article v-for="m in messages" :key="m.id" :class="m.role">
        <MarkdownRenderer v-if="m.role==='assistant' && m.content" class="chat-reading" :content="m.content" />
        <p v-else :class="{ 'chat-reading': m.content }">{{m.content||m.errorMessage||'正在回答…'}}</p>
        <KnowledgeSources :items="m.citations"/>
        <button v-if="m.role==='assistant'&&m.status==='completed'" @click="save(m)">保存为学习笔记</button>
      </article>
    </template>
  </div>
  <small v-if="notice">{{notice}}</small><p v-if="error" role="alert">{{error}}</p>
  <label v-if="!debug"><input type="checkbox" v-model="general"/> 资料不足时允许使用通用知识</label>
  <form @submit.prevent="ask"><textarea v-model="question" rows="3" maxlength="8000" placeholder="围绕资料提问…" :disabled="busy" @keydown.ctrl.enter.prevent="ask"/><button class="knowledge-primary" :disabled="busy||!question.trim()">{{busy?'处理中…':debug?'运行检索':'发送问题'}}</button></form>
</template>
