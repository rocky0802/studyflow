<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import { BUSINESS_TIME_ZONE, formatBusinessTime, timeZoneLabel } from '@/shared/utils/businessTime';
import { knowledgeApi } from '@/modules/knowledge/api/knowledge.api';
import { useProviderStore } from '@/modules/provider/stores/provider.store';
import type { ScheduledTask, ScheduleType, TaskTemplate, TaskType } from '../types/tasks';
import { scheduleLabels, taskTypeLabels } from '../types/tasks';
import { tasksApi } from '../api/tasks';
import { getLearningSettings } from '@/modules/settings/api/settings.api';

const props = defineProps<{ task?: ScheduledTask; template?: TaskTemplate; busy?:boolean; requestError?:string }>();
const emit = defineEmits<{ close: []; save: [task: Partial<ScheduledTask>] }>();
const providers = useProviderStore();
const defaults = { id: props.task?.id, name: props.task?.name || props.template?.defaultConfig.name || '', description: props.task?.description || props.template?.defaultConfig.description || '', type: props.task?.type || props.template?.defaultConfig.type || 'reminder', enabled: props.task?.enabled ?? props.template?.defaultConfig.enabled ?? true, scheduleType: props.task?.scheduleType || props.template?.defaultConfig.scheduleType || 'daily', cronExpression: props.task?.cronExpression || '', timezone: props.task?.timezone || BUSINESS_TIME_ZONE, runTime: props.task?.runTime || props.template?.defaultConfig.runTime || '09:00', weekdays: props.task?.weekdays || [1, 2, 3, 4, 5], intervalValue: props.task?.intervalValue || 1, intervalUnit: props.task?.intervalUnit || 'hour', dayOfMonth: props.task?.dayOfMonth || 1, modelConfigId: props.task?.modelConfigId || '', prompt: props.task?.prompt || props.template?.defaultConfig.prompt || '', systemPrompt: props.task?.systemPrompt || '', content: props.task?.content || props.template?.defaultConfig.content || '', maxOutputTokens: props.task?.maxOutputTokens || 1200, temperature: props.task?.temperature ?? 0.7, outputFormat: props.task?.outputFormat || 'markdown', notificationChannels: props.task?.notificationChannels || ['in_app'], notificationCondition: props.task?.notificationCondition || 'always', timeoutSeconds: props.task?.timeoutSeconds || 120, startAt: props.task?.startAt || '', endAt: props.task?.endAt || '', maxRuns: props.task?.maxRuns || undefined, retryCount: props.task?.retryCount ?? 1, retryIntervalMinutes: props.task?.retryIntervalMinutes || 10, allowConcurrent: props.task?.allowConcurrent || false, missedRunPolicy: props.task?.missedRunPolicy || 'skip' };
if(!props.task){
  const parts=formatBusinessTime(Date.now()+300000,'short').split(' ');
  defaults.startAt=parts[0];
  if(!props.template?.defaultConfig.runTime || defaults.scheduleType==='once')defaults.runTime=parts[1];
  defaults.type=props.template?.taskType || defaults.type;
  defaults.weekdays=props.template?.defaultConfig.weekdays || defaults.weekdays;
}
const form = reactive({...defaults,knowledgeBaseId:props.task?.knowledgeBaseId||''});
let original=JSON.stringify(form);
const libraries=ref<Awaited<ReturnType<typeof knowledgeApi.list>>>([]);
const advanced = ref(false);
const error = ref('');
const zoneReady = ref(!!props.task);
const zoneError = ref(false);
const reviewTime = ref('');
const reviewTimeEdited = ref(false);
const usesReviewDefault = computed(() => !props.task && form.type === 'review' && !reviewTimeEdited.value);
async function loadDefaults() {
  zoneError.value = false;
  try {
    const prefs = await getLearningSettings();
    const [date, time] = formatBusinessTime(Date.now()+300000, 'short', prefs.timezone).split(' ');
    if (!prefs.timezone || !time) throw new Error('Invalid timezone');
    const clean = JSON.stringify(form) === original;
    form.timezone = prefs.timezone;
    if (form.startAt === defaults.startAt) form.startAt = date;
    reviewTime.value = prefs.reviewTime;
    if (usesReviewDefault.value) form.runTime = prefs.reviewTime;
    else if (!reviewTimeEdited.value && (!props.template?.defaultConfig.runTime || form.scheduleType === 'once')) form.runTime = time;
    if (clean) original = JSON.stringify(form);
    zoneReady.value = true;
  } catch {
    zoneError.value = true;
  }
}
if (!props.task) void loadDefaults();
watch(usesReviewDefault, use => { if (use && reviewTime.value) form.runTime = reviewTime.value; });
function editRunTime(event: Event) {
  form.runTime = (event.target as HTMLInputElement).value;
  reviewTimeEdited.value = true;
}
const modelOptions = computed(() => providers.available('chat').map(model => ({ ...model, provider: providers.providers.find(item => item.id === model.providerId)?.name || '模型服务' })));
const modelUnavailable = computed(() => !providers.providers.length && !providers.models.length);
const types = Object.entries(taskTypeLabels).filter(([key]) => key !== 'weekly_report') as Array<[TaskType, string]>;
const schedules = Object.entries(scheduleLabels) as Array<[ScheduleType, string]>;
const weekdays = ['一', '二', '三', '四', '五', '六', '日'];
const acceptsKnowledge = computed(() => form.type === 'ai' || form.type === 'knowledge');
watch(acceptsKnowledge, async enabled => {
  if (!enabled) { form.knowledgeBaseId = ''; return; }
  try { libraries.value = await knowledgeApi.list(); } catch (e) { error.value = (e as Error).message; }
}, { immediate: true });
function close() { if(!props.busy && (JSON.stringify(form)===original || window.confirm('表单有未保存的修改，确定关闭吗？')))emit('close'); }
const schedule=computed<Partial<ScheduledTask>>(()=>{
  const {id,type,scheduleType,timezone,enabled,startAt}=form;
  return {id,type,scheduleType,timezone,enabled,startAt,
    runTime:['interval','cron'].includes(scheduleType) || (usesReviewDefault.value && !reviewTime.value)
      ? undefined : form.runTime || undefined,
    endAt:scheduleType==='once'?undefined:form.endAt || undefined,
    maxRuns:scheduleType==='once'?1:form.maxRuns ?? undefined,
    weekdays:scheduleType==='weekly'?[...form.weekdays]:undefined,
    dayOfMonth:scheduleType==='monthly'?form.dayOfMonth:undefined,
    intervalValue:scheduleType==='interval'?form.intervalValue:undefined,
    intervalUnit:scheduleType==='interval'?form.intervalUnit:undefined,
    cronExpression:scheduleType==='cron'?form.cronExpression.trim():undefined};
});
function save() {
  if(props.busy || !zoneReady.value)return;
  if (!form.name.trim()) { error.value = '请输入任务名称'; return; }
  if (acceptsKnowledge.value && !form.prompt.trim()) { error.value = '请填写任务指令'; return; }
  error.value='';
  emit('save',{...form,...schedule.value,name:form.name.trim(),notificationChannels:[...form.notificationChannels]});
}
function toggleChannel(channel: 'in_app' | 'qqbot' | 'email') { form.notificationChannels = form.notificationChannels.includes(channel) ? form.notificationChannels.filter(item => item !== channel) : [...form.notificationChannels, channel]; }
const schedulePreview=ref<string[]>([]),previewStatus=ref('');
watch([schedule,zoneReady],([payload,ready],_,cleanup)=>{
  if(!ready)return;
  let live=true;
  schedulePreview.value=[];previewStatus.value='正在计算…';
  const timer=setTimeout(async()=>{
    try {
      const times=await tasksApi.preview(payload);
      if(!live)return;
      schedulePreview.value=times.map(t=>formatBusinessTime(t,'full',payload.timezone));
      previewStatus.value=times.length?'':payload.enabled?'暂无后续计划':'暂停期间不安排执行';
    } catch(e){if(live)previewStatus.value=(e as Error).message;}
  },300);
  cleanup(()=>{live=false;clearTimeout(timer);});
},{immediate:true});
</script>
<template>
<Teleport to="body">
<div v-overlay="close" class="task-overlay">
<section class="task-drawer" role="dialog" aria-modal="true" aria-labelledby="task-form-title">
<header class="task-drawer-head">
<div>
<p>{{ form.id ? 'EDIT TASK' : 'NEW AUTOMATION' }}</p>
<h2 id="task-form-title">{{ form.id ? '编辑任务' : '创建任务' }}</h2>
</div>
<button class="task-icon-button" type="button" aria-label="关闭" @click="close">
<AppIcon name="close" />
</button>
</header>
<div class="task-drawer-body">
<section class="task-form-section">
<h3>基本信息</h3>
<label>任务名称 <b>*</b>
<input v-model="form.name" maxlength="80" placeholder="例如：每日学习计划" />
</label>
<label>任务描述<textarea v-model="form.description" rows="2" placeholder="简单说明任务目标" />
</label>
<div class="task-form-grid">
<label>任务类型<select v-model="form.type">
<option v-for="[key,label] in types" :key="key" :value="key">{{ label }}</option>
</select>
</label>
<label class="task-check-field">
<input v-model="form.enabled" type="checkbox" /> 创建后立即启用</label>
</div>
</section>
<section class="task-form-section">
<h3>执行内容</h3>
<template v-if="form.type === 'reminder' || form.type === 'qqbot'">
<label>提醒标题<input v-model="form.content" placeholder="提醒内容" />
</label>
<label>提醒内容<textarea v-model="form.prompt" rows="3" placeholder="详细说明" />
</label>
<p v-if="form.type === 'qqbot'" class="task-inline-note">通过官方机器人私聊发送至保存时绑定的本人 QQ。受官方主动消息权限和频率限制，失败不自动重发。</p>
</template>
<template v-else-if="acceptsKnowledge || form.type === 'review'">
<label>AI 模型<select v-model="form.modelConfigId">
<option value="">使用默认聊天模型</option>
<option v-for="model in modelOptions" :key="model.id" :value="model.id">{{ model.provider }} · {{ model.displayName }}{{ model.enabled ? ' · 可用' : '' }}</option>
</select>
</label>
<p v-if="modelUnavailable" class="task-inline-note">没有已配置的模型，请先在<a href="/providers">模型服务</a>中添加并启用模型。</p>
<label v-if="acceptsKnowledge">复习资料<select v-model="form.knowledgeBaseId">
<option value="">{{ form.type === 'knowledge' ? '请选择知识库' : '不使用知识库' }}</option>
<option v-for="b in libraries" :key="b.id" :value="b.id" :disabled="!b.readyDocumentCount">{{b.name}} · 已索引 {{b.readyDocumentCount}}</option>
</select></label>
<small v-if="form.knowledgeBaseId">每次按用户指令检索并生成有来源的回答，使用知识库提示词和模型默认输出上限。会发送资料片段，可能产生费用。</small>
<label v-else>系统提示词<textarea v-model="form.systemPrompt" rows="2" placeholder="可选" />
</label>
<label>用户 Prompt <b>*</b>
<textarea v-model="form.prompt" rows="4" placeholder="描述 AI 每次执行时需要完成的内容" />
</label>
<div v-if="!form.knowledgeBaseId" class="task-form-grid">
<label>最大输出 Token<input v-model.number="form.maxOutputTokens" type="number" min="64" max="32000" />
</label>
<label>输出格式<select v-model="form.outputFormat">
<option value="markdown">Markdown</option>
<option value="text">纯文本</option>
<option value="json">JSON</option>
</select>
</label>
</div>
</template>
<template v-else>
<label>{{ form.type === 'knowledge' ? '执行指令' : '任务内容' }}<textarea v-model="form.prompt" rows="3" placeholder="描述要执行的内容" />
</label>
<p class="task-inline-note">该任务类型暂未连接后端能力，当前保存的是配置草稿。</p>
</template>
</section>
<section class="task-form-section">
<h3>执行时间</h3>
<label>调度方式<select v-model="form.scheduleType">
<option v-for="[key,label] in schedules" :key="key" :value="key">{{ label }}</option>
</select>
</label>
<div v-if="form.scheduleType === 'cron'" class="task-cron-editor">
<label>Spring Cron 表达式<input v-model="form.cronExpression" placeholder="0 0 9 * * ?" />
</label>
<small>六字段格式：秒 分 时 日 月 周，例如每天 09:00 为 <code>0 0 9 * * ?</code>
</small>
<div>
<button type="button" @click="form.cronExpression = '0 0 9 * * ?'">每天 09:00</button>
<button type="button" @click="form.cronExpression = '0 0 9 ? * MON-FRI'">工作日 09:00</button>
</div>
</div>
<template v-else>
<div class="task-form-grid">
<label v-if="form.scheduleType === 'interval'">间隔数值<input v-model.number="form.intervalValue" type="number" min="1" />
</label>
<label v-if="form.scheduleType === 'interval'">时间单位<select v-model="form.intervalUnit">
<option value="minute">分钟</option>
<option value="hour">小时</option>
<option value="day">天</option>
</select>
</label>
<label v-if="form.scheduleType === 'monthly'">每月日期<input v-model.number="form.dayOfMonth" type="number" min="1" max="31" />
</label>
<label v-if="form.scheduleType !== 'interval'">执行时间<input :value="usesReviewDefault && !reviewTime ? '' : form.runTime" type="time" @input="editRunTime" />
</label>
<small v-if="form.scheduleType !== 'interval' && usesReviewDefault && !reviewTime">未填写时，按学习偏好中的默认复习时间执行。</small>
</div>
<p v-if="form.scheduleType === 'monthly'" class="task-inline-note">当月份没有所选日期时，跳过该月。</p>
<div v-if="form.scheduleType === 'weekly'" class="task-weekdays">
<span>执行星期</span>
<button v-for="(day,index) in weekdays" :key="day" type="button" :class="{ active: form.weekdays.includes(index + 1) }" @click="form.weekdays = form.weekdays.includes(index + 1) ? form.weekdays.filter(item => item !== index + 1) : [...form.weekdays, index + 1]">{{ day }}</button>
</div>
</template>
<div class="task-form-grid">
<label>执行时区<input :value="zoneReady ? timeZoneLabel(form.timezone) : zoneError ? '读取失败' : '正在读取…'" readonly />
</label>
<label>{{ form.scheduleType==='once'?'执行日期':'开始日期' }}<input v-model="form.startAt" type="date" />
</label>
</div>
<div v-if="form.scheduleType!=='once'" class="task-form-grid">
<label>结束日期<input v-model="form.endAt" type="date" />
</label>
<label>最大执行次数<input v-model.number="form.maxRuns" type="number" min="1" placeholder="不限" />
</label>
</div>
<div class="task-preview">
<strong>预计执行时间{{ zoneReady ? ` · ${timeZoneLabel(form.timezone)}` : '' }}</strong>
<span v-if="previewStatus" role="status">{{previewStatus}}</span>
<span v-for="item in schedulePreview" :key="item">{{ item }}</span>
</div>
</section>
<section class="task-form-section">
<h3>通知方式</h3>
<div class="task-channel-list">
<label>
<input :checked="form.notificationChannels.includes('in_app')" type="checkbox" @change="toggleChannel('in_app')" /> 站内消息</label>
<label>
<input :checked="form.type === 'qqbot' || form.notificationChannels.includes('qqbot')" :disabled="form.type === 'qqbot'" type="checkbox" @change="toggleChannel('qqbot')" /> QQ Bot（本人）</label>
<label>
<input :checked="form.notificationChannels.includes('email')" type="checkbox" @change="toggleChannel('email')" /> 邮件通知</label>
</div>
<p class="task-inline-note">仅向系统通知设置中已开启的渠道发送。邮件需先选择发件账户并验证本人邮箱。</p>
<label>通知条件<select v-model="form.notificationCondition">
<option value="always">每次执行完成后通知</option>
<option value="success">仅执行成功时通知</option>
<option value="failure">仅执行失败时通知</option>
</select>
</label>
</section>
<details class="task-form-section task-advanced" :open="advanced">
<summary @click.prevent="advanced = !advanced">高级设置 <AppIcon name="chevron" :size="15" />
</summary>
<div class="task-form-grid">
<label>执行超时（秒）<input v-model.number="form.timeoutSeconds" type="number" min="10" />
</label>
<label>失败重试次数<input v-model.number="form.retryCount" type="number" min="0" max="5" />
</label>
<label>重试间隔（分钟）<input v-model.number="form.retryIntervalMinutes" type="number" min="1" />
</label>
<label>错过执行时间<select v-model="form.missedRunPolicy">
<option value="skip">跳过本次执行</option>
<option value="catch_up">恢复后补执行一次</option>
</select>
</label>
</div>
<label class="task-check-field">
<input v-model="form.allowConcurrent" type="checkbox" /> 允许并发执行</label>
</details>
</div>
<footer class="task-drawer-foot">
<button v-if="zoneError" class="task-button task-button-quiet" type="button" @click="loadDefaults">时区读取失败，点击重试</button>
<span v-if="error || requestError" class="task-form-error" role="alert">{{ error || requestError }}</span>
<button class="task-button task-button-quiet" type="button" @click="close">取消</button>
<button class="task-button task-button-primary" type="button" :disabled="busy || !zoneReady" @click="save">{{ busy?'正在保存…':form.id ? '保存修改' : '保存任务' }}</button>
</footer>
</section>
</div>
</Teleport>
</template>

