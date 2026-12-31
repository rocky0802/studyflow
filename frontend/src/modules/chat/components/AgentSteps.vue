<script setup lang="ts">
import { formatBusinessTime, parseBusinessTime, timeZoneLabel } from '@/shared/utils/businessTime';
import { computed, onUnmounted, ref, watch } from 'vue';
import { chatApi, type AgentStep } from '../api/chat.api';

const props=defineProps<{steps:AgentStep[]}>();
const emit=defineEmits<{refresh:[];edit:[text:string]}>();
const labels:Record<string,string>={
  draft_email:'生成对话草稿',summarize_email:'读取邮件供总结',reply_email:'回复邮件',forward_email:'转发邮件',
  select_tools:'选择工具',search_notes:'查询笔记',get_note:'读取笔记',search_note_tags:'查询分类标签',create_note:'新建笔记',
  append_note:'追加笔记',update_note:'覆盖笔记正文',delete_note:'移入回收站',get_memory_summary:'读取记忆',save_user_memory:'追加记忆',
  update_user_memory:'替换记忆',delete_user_memory:'清空记忆',list_notifications:'查询通知',mark_notification_read:'标记通知已读',
  get_qq_bot_status:'查询 QQ 机器人',list_knowledge_bases:'查询知识库',list_documents:'查询文档',retrieve_document_chunks:'读取文档分块',
  send_qq_message:'发送 QQ 消息',search_sent_emails:'查询发件箱',update_scheduled_task:'修改定时提醒',
  search_knowledge_base:'检索知识库',create_knowledge_base:'新建知识库',list_attachments:'查询附件',add_document_to_knowledge_base:'导入文档',
  get_document_processing_status:'查询解析状态',delete_document:'删除知识库文档',
  list_recordings:'查询服务器音频',get_recording_transcript:'读取已有转写',list_ocr_records:'查询 OCR 文档',get_ocr_result:'读取 OCR 结果',
  analyze_recording:'分析云端录音',save_recording_note:'保存录音笔记',
  get_learning_preferences:'读取学习偏好',get_weekly_learning_stats:'读取学习统计',get_learning_progress:'读取学习进度',
  list_learning_tasks:'查询待办',create_learning_task:'新建待办',complete_learning_task:'完成待办',list_mail_accounts:'查询邮箱',
  search_emails:'查询邮件',get_email:'读取邮件',sync_mail:'同步邮箱',mark_email_read:'标记邮件已读',flag_email:'修改邮件星标',send_email:'发送邮件',
  list_scheduled_tasks:'查询定时任务',get_task_executions:'查询执行记录',create_scheduled_task:'创建定时提醒',
  get_scheduled_task:'查看任务详情',schedule_weekly_report:'授权学习周报',
  pause_scheduled_task:'暂停任务',resume_scheduled_task:'恢复任务',delete_scheduled_task:'删除任务',
};
const status:Record<string,string>={completed:'已完成',waiting:'待确认',running:'执行中',failed:'失败',uncertain:'结果待核实',stopped:'已停止',interrupted:'已中断',expired:'已过期',rejected:'已拒绝',partial:'部分完成'};
const keys:Record<string,string>={title:'标题',content:'正文',folderId:'分类 ID',tags:'标签',tagIds:'标签 ID',source:'来源',sourceId:'来源 ID',
  from:'发件人',to:'收件人',cc:'抄送',subject:'主题',body:'正文',preview:'正文摘要',sentAt:'发送时间',automatic:'授权自动发送',
  createdAt:'创建时间',folder:'分类',excerpt:'摘要',wordCount:'字数',baseName:'知识库',sourceType:'来源类型',status:'状态',progress:'处理进度',chunkCount:'分块数',parsed:'已解析',
  todaySeconds:'今日时长',weekSeconds:'本周时长',weekCompleted:'本周已完成',weekPlanned:'本周计划',streak:'连续学习天数',weekCompletionPercent:'本周完成率',
  studySeconds:'学习时长',planned:'计划任务',completed:'已完成',percent:'目标进度',targetMinutes:'目标（分钟）',
  name:'名称',description:'说明',type:'类型',timezone:'时区',runTime:'执行时间',maxRuns:'最多执行次数',runCount:'已执行次数',endAt:'截止日期',
  startAt:'开始日期',scheduleType:'周期',weekdays:'星期',notificationChannels:'通知渠道',retryCount:'重试次数',nextRunAt:'下次执行'};
const values:Record<string,string>={accepted:'SMTP 已接受，非送达回执',draft:'对话草稿，尚未发送',once:'仅一次',daily:'每天',weekly:'每周',in_app:'站内通知',reminder:'提醒',weekly_report:'学习周报'};
function display(key:string,value:unknown):string {
  if(key==='timezone'&&typeof value==='string')return timeZoneLabel(value);
  if(Array.isArray(value))return value.map(v=>display(key,v)).join('、')||'无';
  if(typeof value==='boolean')return value?'是':'否';
  if(typeof value==='number'&&key.endsWith('Seconds'))return `${Math.floor(value/3600)} 小时 ${Math.floor(value/60)%60} 分 ${value%60} 秒`;
  if(['percent','weekCompletionPercent','progress'].includes(key))return `${value}%`;
  if(['nextRunAt','createdAt','sentAt','下次执行','截止时间','提醒时间'].includes(key)&&typeof value==='string'){
    const instant=parseBusinessTime(value.replace(/\[[^\]]+\]$/, ''));
    return Number.isFinite(instant.getTime()) ? formatBusinessTime(instant) : value;
  }
  const raw=String(value);
  if(['scheduleType','notificationChannels','type','status'].includes(key)&&Object.hasOwn(values,raw))return values[raw];
  return raw;
}
const last=computed(()=>props.steps[props.steps.length-1]);
const pending=computed(()=>props.steps.find(s=>s.confirmation));
const busy=ref(false), issue=ref(''), now=ref(Date.now()), consumed=ref('');
let timer:number|undefined;
watch(()=>pending.value?.confirmation?.id,id=>{
  window.clearInterval(timer);issue.value='';now.value=Date.now();
  if(id)timer=window.setInterval(()=>{now.value=Date.now();},1000);
},{immediate:true});
onUnmounted(()=>window.clearInterval(timer));
const remaining=computed(()=>Math.max(0,Math.ceil((Date.parse(pending.value?.confirmation?.expiresAt||'')-now.value)/1000)));
function link(s:AgentStep){
  if(s.status!=='completed')return;
  const id=s.resourceId && encodeURIComponent(s.resourceId);
  if(/_note(s|_tags)?$/.test(s.tool))return id && s.tool!=='delete_note'?`/notes/${id}`:'/notes';
  if(/knowledge|document|_ocr_/.test(s.tool))return id?`/knowledge/${id}`:'/knowledge';
  if(/scheduled|task_executions|weekly_report/.test(s.tool))return id && s.tool!=='delete_scheduled_task'?`/scheduler?task=${id}`:'/scheduler';
  if(s.tool==='draft_email')return;
  if(id && ['send_email','reply_email','forward_email'].includes(s.tool))return `/mail?message=${id}`;
  if(s.tool.includes('mail'))return '/mail';
  if(s.tool.includes('notification'))return '/notifications';
  if(s.tool.includes('memory')||s.tool.includes('preferences'))return '/settings';
  if(s.tool.includes('learning'))return '/dashboard';
  if(s.tool.includes('qq_bot')||s.tool==='send_qq_message')return '/bot';
}
async function decide(approve:boolean,edit=false){
  const step=pending.value, request=step?.confirmation;
  if(!step||!request||busy.value||!remaining.value||consumed.value===request.id)return;
  busy.value=true;issue.value='';
  try{
    await chatApi.decide(step.taskId,request.id,approve);
    consumed.value=request.id;
    if(edit)emit('edit','请根据以下草稿重新准备邮件，发送前请让我确认：\n'+Object.entries(request.preview).map(([k,v])=>`${k}：${v}`).join('\n'));
  }catch(e){issue.value=(e as Error).message;}
  finally{busy.value=false;emit('refresh');}
}
</script>

<template>
  <section class="agent-record" aria-label="智能体执行记录">
    <details>
      <summary>{{ steps.length }} 个步骤 · {{ status[last.taskStatus] || last.taskStatus }} · {{ labels[last.tool] || last.tool }} <span>{{status[last.status]}}</span></summary>
      <ol>
        <li v-for="s in steps" :key="`${s.taskId}:${s.step}`">
          <strong>{{labels[s.tool] || s.tool}}</strong> · {{status[s.status] || s.status}} · {{formatBusinessTime(s.startedAt)}}
          <div>{{s.summary}} <RouterLink v-if="link(s)" :to="link(s)!">查看</RouterLink></div>
        </li>
      </ol>
    </details>
    <template v-for="s in steps" :key="s.taskId+'-'+s.step">
      <div v-if="s.card || (s.resourceId && link(s)) || ['failed','uncertain','interrupted','expired','rejected'].includes(s.status)" class="result">
        <strong>{{s.summary}}</strong>
        <dl v-if="s.card"><template v-for="(value,key) in s.card" :key="key">
          <template v-if="key!=='citations' && value!=null && !(key==='weekdays' && s.card.scheduleType!=='weekly')">
            <dt>{{keys[key] || key}}</dt><dd>{{display(key,value)}}</dd>
          </template>
        </template></dl>
        <ol v-if="s.resourceId && s.card?.citations?.length">
          <li v-for="ref in s.card.citations" :key="ref.id">
            <RouterLink :to="{name:'knowledge-detail',params:{knowledgeId:s.resourceId},query:{doc:ref.documentId,position:ref.chunkIndex,chunk:ref.id}}">
              {{ref.documentName}} · <template v-if="ref.pageNumber!=null">第 {{ref.pageNumber}} 页 · </template>分块 {{ref.chunkIndex+1}}
            </RouterLink>
          </li>
        </ol>
        <RouterLink v-if="link(s)" :to="link(s)!">{{s.tool.endsWith('_note')?'查看笔记':s.tool.includes('learning')?'查看工作台':'查看结果'}}</RouterLink>
      </div>
    </template>
    <div v-if="pending?.confirmation && consumed!==pending.confirmation.id" class="approval">
      <strong>请确认：{{labels[pending.tool] || pending.tool}}</strong>
      <dl><template v-for="(value,key) in pending.confirmation.preview" :key="key">
        <dt>{{keys[key] || key}}</dt><dd>{{display(key,value)}}</dd>
      </template></dl>
      <p>{{remaining?`${remaining} 秒后过期，拒绝将停止后续步骤。`:'确认已过期。'}}已完成的操作不会撤销。</p>
      <button type="button" :disabled="busy||!remaining" @click="decide(true)">{{pending.tool==='send_email'?'确认发送':pending.tool==='schedule_weekly_report'?'授权并创建周报':pending.tool==='create_scheduled_task'?'确认创建':'确认执行'}}</button>
      <button v-if="pending.tool==='send_email'" type="button" :disabled="busy||!remaining" @click="decide(false,true)">取消并编辑</button>
      <button type="button" :disabled="busy||!remaining" @click="decide(false)">拒绝</button>
    </div>
    <div v-if="issue" role="alert">{{issue}}</div>
  </section>
</template>

<style scoped>
.agent-record{margin:8px 0 14px;padding:12px 16px;border:1px solid var(--line);border-radius:12px;background:var(--surface-muted);color:var(--text);font-size:var(--font-size-helper);line-height:1.7;overflow-wrap:anywhere}
summary,button{cursor:pointer}summary span,li,p{color:var(--text-muted)}strong,a{color:var(--text)}ol{padding-left:20px}li+li{margin-top:8px}
.approval,.result{margin-top:8px;padding-top:8px;border-top:1px solid var(--line)}
dl{display:grid;grid-template-columns:minmax(4em,auto) 1fr;gap:6px 12px;max-height:40vh;overflow:auto}dt{color:var(--text-muted)}dd{margin:0;white-space:pre-wrap;unicode-bidi:plaintext}
button{padding:6px 12px;margin:4px 8px 0 0;border:1px solid var(--line);background:var(--surface);color:var(--text);border-radius:7px}button:first-of-type{background:var(--text);color:var(--surface)}button:disabled{opacity:.55;cursor:default}
</style>
