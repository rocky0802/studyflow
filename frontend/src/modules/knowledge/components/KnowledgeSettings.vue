<script setup lang="ts">
import { ref,reactive,onMounted } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import { useProviderStore } from '@/modules/provider/stores/provider.store';
import { knowledgeApi } from '../api/knowledge.api';
import { categories,type KnowledgeBase,type KnowledgeCreatePayload } from '../types/knowledge.types';
const props=defineProps<{base?:KnowledgeBase}>();
const emit=defineEmits<{close:[];saved:[base:KnowledgeBase]}>();
const providers=useProviderStore(),b=props.base;
const form=reactive<KnowledgeCreatePayload>({name:b?.name||'',description:b?.description||'',category:b?.category||categories[0]!,icon:b?.icon||'book',tags:[],
  embeddingModelId:b?.embeddingModelId||'',rerankModelId:b?.rerankModelId||'',chatModelId:b?.chatModelId||'',chunkSize:b?.chunkSize??512,
  chunkOverlap:b?.chunkOverlap??64,topK:b?.topK??5,similarityThreshold:b?.similarityThreshold??null,strategy:b?.strategy||'VECTOR',splitStrategy:b?.splitStrategy||'STRUCTURE'});
const tags=ref(b?.tags.join('，')||''),busy=ref(false),error=ref('');
const snapshot = () => JSON.stringify([form, tags.value]);
let initial = snapshot();
function close() { if (!busy.value && (snapshot() === initial || confirm('确定放弃未保存的知识库设置？'))) emit('close'); }
onMounted(async()=>{
  await providers.initialize();
  if(!b && snapshot() === initial){
    form.embeddingModelId ||= providers.defaults.embedding || '';
    form.rerankModelId ||= providers.defaults.rerank || '';
    initial = snapshot();
  }
});
async function save() {
  if(busy.value || !form.name.trim()) return;
  if(b?.documentCount && (form.embeddingModelId!==b.embeddingModelId || form.chunkSize!==b.chunkSize || form.chunkOverlap!==b.chunkOverlap || form.splitStrategy!==b.splitStrategy)
    && !confirm('保存将重建全部资料索引，现有片段引用将失效，调用模型可能产生费用。继续吗？')) return;
  busy.value=true;error.value='';
  try { emit('saved',await knowledgeApi.save({...form,similarityThreshold:typeof form.similarityThreshold==='number'?form.similarityThreshold:null,tags:tags.value.split(/[,，]/).map(t=>t.trim()).filter(Boolean)},b?.id)); }
  catch(e) {error.value=(e as Error).message;} finally {busy.value=false;}
}
</script>
<template>
  <Teleport to="body"><div v-overlay="close" class="knowledge-modal-backdrop">
    <form class="knowledge-dialog" role="dialog" aria-modal="true" aria-labelledby="kb-title" @submit.prevent="save">
      <header><div><p class="knowledge-eyebrow">KNOWLEDGE BASE</p><h2 id="kb-title">{{b?'知识库设置':'新建知识库'}}</h2></div><button type="button" class="knowledge-icon-button" aria-label="关闭" :disabled="busy" @click="close"><AppIcon name="close"/></button></header>
      <div class="knowledge-dialog-body">
        <label>知识库名称<input v-model="form.name" required maxlength="80" placeholder="例如：数据结构与算法" autofocus /></label>
        <label>简介<textarea v-model="form.description" maxlength="500" rows="2" placeholder="这组资料的学习目标"/></label>
        <div class="knowledge-form-grid"><label>分类<select v-model="form.category"><option v-for="c in categories" :key="c">{{c}}</option></select></label><label>图标<select v-model="form.icon"><option value="book">书籍</option><option value="database">数据库</option><option value="file">文件</option></select></label></div>
        <label>标签<input v-model="tags" placeholder="以逗号分开，最多 12 个" /></label>
        <p v-if="!form.embeddingModelId" class="knowledge-form-note">暂未选择 Embedding，可先保存与解析，语义索引不可用。<RouterLink to="/providers">配置模型</RouterLink></p>
        <details><summary>模型与高级设置</summary>
          <label>Embedding 模型<select v-model="form.embeddingModelId"><option value="">仅解析</option><option v-for="m in providers.available('embedding')" :key="m.id" :value="m.id">{{m.displayName}}</option></select></label>
          <label>Rerank 模型<select v-model="form.rerankModelId"><option value="">不重排</option><option v-for="m in providers.available('rerank')" :key="m.id" :value="m.id">{{m.displayName}}</option></select></label>
          <label>对话及图片识别模型<select v-model="form.chatModelId"><option value="">使用默认聊天及 OCR / 视觉模型</option><option v-for="m in providers.available('chat')" :key="m.id" :value="m.id">{{m.displayName}}</option></select></label>
          <div class="knowledge-form-grid">
            <label>分块策略<select v-model="form.splitStrategy"><option value="STRUCTURE">结构优先</option><option value="WINDOW">固定窗口</option><option value="TOKEN">词法 Token（非模型计费单位）</option></select></label>
            <label>检索策略<select v-model="form.strategy"><option value="VECTOR">向量</option><option value="HYBRID">向量 + 关键词</option><option value="KEYWORD">关键词（无需向量）</option></select></label>
            <label>分块（{{form.splitStrategy==='TOKEN'?'词元':'字符'}}）<input type="number" min="128" max="4000" required v-model.number="form.chunkSize"/></label>
            <label>重叠（{{form.splitStrategy==='TOKEN'?'词元':'字符'}}）<input type="number" min="0" :max="Math.min(1000,Math.floor(form.chunkSize/2))" required v-model.number="form.chunkOverlap"/></label>
            <label>Top K<input type="number" min="1" max="20" required v-model.number="form.topK"/></label>
            <label>向量余弦阈值<input type="number" min="-1" max="1" step="any" placeholder="不限制" v-model.number="form.similarityThreshold"/></label>
          </div>
        </details>
        <small>索引、识图和问答会向所选模型服务商发送相应资料或片段，可能产生费用。</small>
        <p v-if="error" role="alert">{{error}}</p>
      </div>
      <footer><button class="knowledge-ghost" type="button" :disabled="busy" @click="close">取消</button><button class="knowledge-primary" :disabled="busy||!form.name.trim()">{{busy?'保存中…':b?'保存更改':'创建知识库'}}</button></footer>
    </form>
  </div></Teleport>
</template>
