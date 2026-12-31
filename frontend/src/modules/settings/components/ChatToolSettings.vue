<script setup lang="ts">
import { computed,onMounted,ref } from 'vue';
import { baseUrl } from '@/shared/api/client';
import { chatApi,type ChatToolConfig,type SearchConnectionResult } from '@/modules/chat/api/chat.api';
import SettingsSection from './SettingsSection.vue';
import SettingsItem from './SettingsItem.vue';

const props=defineProps<{section:'search'|'optimizer'}>();
const form=ref<ChatToolConfig>(),saved=ref<ChatToolConfig>(),busy=ref(false),message=ref(''),key=ref(''),removeKey=ref(false);
const diagnostics=ref<SearchConnectionResult>();
const searchForm=ref<HTMLFormElement>();
const hasStoredKey=computed(()=>!!saved.value?.hasKey && saved.value.searchProvider===form.value?.searchProvider && saved.value.baseUrl===form.value?.baseUrl);
function trusted(url:URL){return url.protocol==='https:' || ['localhost','127.0.0.1','[::1]'].includes(url.hostname);}
const keyAllowed=trusted(new URL(window.location.href))&&trusted(new URL(baseUrl,window.location.origin));
function fillDefault(){
  if(!form.value)return;
  form.value.baseUrl=form.value.providerDefaults[form.value.searchProvider] || '';
  key.value='';removeKey.value=false;
}
function load(data:ChatToolConfig){saved.value=data;form.value={...data};}
async function submit(action:'load'|'save'|'test'){
  if(busy.value || (action==='test' && !searchForm.value?.reportValidity()))return;
  busy.value=true;message.value='';diagnostics.value=undefined;
  try {
    if(action==='load')load(await chatApi.tools());
    else if(form.value){
      if(props.section==='optimizer'){
        load(await chatApi.saveOptimizer({optimizerModelId:null,optimizerStyle:form.value.optimizerStyle}));
        message.value='提示词优化设置已保存';return;
      }
      if(key.value&&!keyAllowed)throw new Error('请使用 HTTPS 或本机 localhost 配置搜索密钥');
      const {searchProvider,baseUrl,resultCount,timeoutMs,enabled,searchDepth,language,safeSearch,timeRange,degradeOnFailure}=form.value;
      const data={searchProvider,baseUrl,resultCount,timeoutMs,enabled,timeRange,degradeOnFailure,
        ...(searchProvider==='tavily'?{searchDepth}:{language,safeSearch}),apiKey:key.value||undefined,removeKey:removeKey.value};
      if(action==='test')diagnostics.value=await chatApi.testSearch(data);
      else {
        load(await chatApi.saveSearch(data));
        key.value='';removeKey.value=false;message.value='联网搜索设置已保存至当前账号';
      }
    }
  }catch(e){message.value=(e as Error).message;}
  finally{busy.value=false;}
}
onMounted(()=>submit('load'));
</script>
<template>
  <SettingsSection :title="section==='search'?'搜索服务':'提示词优化'" :description="section==='search'?'保存到当前账号。联网仅在对话中主动开启后使用。':'单独保存到当前账号。优化不会发送消息或修改会话历史。'">
    <form v-if="form" ref="searchForm" @input="diagnostics=undefined" @change="diagnostics=undefined" @submit.prevent="submit('save')">
      <fieldset :disabled="busy">
        <template v-if="section==='optimizer'">
          <SettingsItem title="优化风格"><select v-model="form.optimizerStyle" aria-label="优化风格"><option value="SMART">智能优化</option><option value="CONCISE">简洁优化</option><option value="DETAILED">详细优化</option></select></SettingsItem>
        </template>
        <template v-else>
        <SettingsItem title="启用搜索服务"><button type="button" role="switch" class="switch" aria-label="启用搜索服务" :aria-checked="form.enabled" @click="form.enabled=!form.enabled"><i/></button></SettingsItem>
        <SettingsItem title="搜索服务商"><select v-model="form.searchProvider" aria-label="搜索服务商" @change="fillDefault"><option value="tavily">Tavily</option><option value="searxng">SearXNG</option></select></SettingsItem>
        <SettingsItem title="API Base URL" description="仅限管理员允许的服务地址。"><input type="url" required v-model.trim="form.baseUrl" aria-label="搜索服务地址"/></SettingsItem>
        <SettingsItem title="搜索 API Key" :description="keyAllowed?'后端加密保存，密钥不回显。':'请使用 HTTPS 或本机 localhost 配置密钥。'">
          <input v-model="key" :disabled="removeKey||!keyAllowed" type="password" autocomplete="new-password" maxlength="512" :placeholder="hasStoredKey?'已配置，留空不修改':form.searchProvider==='tavily'?'填写 Tavily API Key':'可留空'" aria-label="搜索 API Key"/>
          <label v-if="hasStoredKey && keyAllowed"><input v-model="removeKey" type="checkbox" @change="if(removeKey){if(form.searchProvider==='tavily')form.enabled=false;key=''}"/>移除</label>
        </SettingsItem>
        <SettingsItem title="结果数量"><input v-model.number="form.resultCount" type="number" required min="1" max="8" aria-label="搜索结果数量"/></SettingsItem>
        <SettingsItem title="超时（毫秒）"><input v-model.number="form.timeoutMs" type="number" required min="1000" max="20000" aria-label="搜索超时"/></SettingsItem>
        <SettingsItem v-if="form.searchProvider==='tavily'" title="搜索深度"><select v-model="form.searchDepth" aria-label="搜索深度"><option value="basic">基础</option><option value="advanced">深入</option></select></SettingsItem>
        <template v-else>
          <SettingsItem title="搜索语言" description="例如 all、zh-CN 或 en。"><input v-model.trim="form.language" required pattern="all|[a-z]{2}(-[A-Z]{2})?" aria-label="搜索语言" /></SettingsItem>
          <SettingsItem title="安全搜索"><select v-model="form.safeSearch" aria-label="安全搜索"><option :value="0">关闭</option><option :value="1">中等</option><option :value="2">严格</option></select></SettingsItem>
        </template>
        <SettingsItem title="时间范围"><select v-model="form.timeRange" aria-label="时间范围"><option value="all">不限</option><option value="day">最近一天</option><option value="week">最近一周</option><option value="month">最近一月</option><option value="year">最近一年</option></select></SettingsItem>
        <SettingsItem title="失败后继续回答" description="回答会明确标注未使用联网资料。"><button type="button" role="switch" class="switch" aria-label="失败后继续回答" :aria-checked="form.degradeOnFailure" @click="form.degradeOnFailure=!form.degradeOnFailure"><i/></button></SettingsItem>
        </template>
        <div class="actions"><button v-if="section==='search'" type="button" class="inline-link" @click="submit('test')">测试当前配置（消耗一次搜索）</button><button type="submit" class="save-button">{{section==='search'?'保存搜索设置':'保存优化设置'}}</button></div>
      </fieldset>
    </form>
    <p v-if="busy||message" role="status">{{busy?'正在请求…':message}}</p>
    <p v-if="diagnostics" role="status">{{diagnostics.provider==='tavily'?'Tavily':'SearXNG'}} · {{diagnostics.success?'连接成功':'测试失败'}} · HTTP {{diagnostics.httpStatus ?? '未收到响应'}} · {{diagnostics.durationMs}} ms · {{diagnostics.resultCount}} 条来源<span v-if="diagnostics.message">。{{diagnostics.message}}</span></p>
    <button v-if="!busy&&!form" type="button" class="inline-link" @click="submit('load')">重新加载</button>
  </SettingsSection>
</template>
<style scoped>
fieldset{border:0;padding:0;min-width:0;margin:0}.actions{display:flex;justify-content:flex-end;align-items:center;gap:16px;flex-wrap:wrap;padding-block:14px}input,select{max-width:100%}p{color:var(--text-soft);font-size:var(--font-size-sm)}
</style>
