<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import { useSettingsStore } from '@/modules/settings/stores/settings.store';
import { transferFiles } from '../composables/useAttachments';
import { chatApi } from '../api/chat.api';
import { effortLabels } from '@/modules/provider/utils/routing';
const props = defineProps<{ modelValue: string; sending: boolean; image?:boolean; configurable?:boolean; submitting?:boolean; blocked?:boolean; demo?:boolean; accept:string; audio:boolean; textModel?:string; editingImage?:boolean; levels?:string[]; conversationId?:string }>();
const web=defineModel<boolean>('web',{default:false});
const effort=defineModel<string>('effort',{default:''});
const optimizing=ref(false),undo=ref<{before:string;after:string}>();
const checkingSearch=ref(false),searchSetup=ref(false);
let contextRevision=0;
let optimization:AbortController|undefined,undoTimer:number|undefined;
function cancelOptimization(){optimization?.abort();optimization=undefined;optimizing.value=false;window.clearTimeout(undoTimer);undo.value=undefined;}
function restore(){if(undo.value&&value.value===undo.value.after)value.value=undo.value.before;undo.value=undefined;focus();}
async function optimize(original=value.value){
  if(optimizing.value||!original.trim()||props.submitting||props.sending)return;
  cancelOptimization();
  const request=optimization=new AbortController();
  const timeout=window.setTimeout(()=>request.abort(),35000);
  const mode=props.image?(props.editingImage?'EDIT':'IMAGE'):'TEXT';
  optimizing.value=true;notice.value='';searchSetup.value=false;
  try {
    const result=await chatApi.optimize(original,mode,props.textModel || undefined,request.signal);
    if(request!==optimization||original!==value.value)return;
    if(request.signal.aborted)throw new Error('优化超时');
    if(!result.optimizedPrompt?.trim())throw new Error('没有收到优化结果');
    undo.value={before:original,after:result.optimizedPrompt};value.value=result.optimizedPrompt;
    undoTimer=window.setTimeout(()=>{undo.value=undefined;},6000);nextTick(focus);
  }catch(e){if(request===optimization)notice.value=request.signal.aborted?'优化超时，已保留原文':(e as Error).message;}
  finally{window.clearTimeout(timeout);if(request===optimization){optimization=undefined;optimizing.value=false;}}
}
async function toggleSearch(){
  if(checkingSearch.value)return;
  notice.value='';searchSetup.value=false;
  if(web.value){web.value=false;return;}
  const revision=contextRevision;
  checkingSearch.value=true;
  try {
    const config=await chatApi.tools();
    if(disposed||revision!==contextRevision)return;
    if(config.enabled&&config.baseUrl&&(config.searchProvider==='searxng'||config.hasKey))web.value=true;
    else {searchSetup.value=true;notice.value='尚未配置联网搜索服务，请前往系统设置完成配置。';}
  }catch(e){if(!disposed&&revision===contextRevision)notice.value=`读取搜索设置失败：${(e as Error).message}`;}
  finally{checkingSearch.value=false;}
}
watch(()=>[props.conversationId,props.image,props.editingImage,props.sending,props.textModel],()=>{contextRevision++;cancelOptimization();searchSetup.value=false;notice.value='';});
const emit = defineEmits<{ 'update:modelValue': [value: string]; send: []; stop: []; add:[files:File[]]; create:[]; options:[] }>();
const picker=ref<HTMLInputElement>(), dragging=ref(false), notice=ref(''), recording=ref(false);
let recorder:MediaRecorder|undefined, disposed=false, timer:number|undefined;
function paste(event:ClipboardEvent) {
  if(props.demo || props.submitting) return;
  const files=transferFiles(event.clipboardData);
  if(files.length) {event.preventDefault();emit('add',files);}
}
function drop(event:DragEvent) {
  dragging.value=false;
  if(!event.dataTransfer?.types.includes('Files')) return;
  event.preventDefault();if(!props.demo && !props.submitting) emit('add',transferFiles(event.dataTransfer));
}
function pick() { if(picker.value) {emit('add',Array.from(picker.value.files || []));picker.value.value='';} }
async function voice() {
  if(recording.value) {recorder?.stop();return;}
  notice.value='';
  if(!props.audio) {notice.value='请先在模型服务配置语音转录模型。';return;}
  if(!navigator.mediaDevices?.getUserMedia || !window.MediaRecorder || !MediaRecorder.isTypeSupported('audio/webm')) {
    notice.value='当前环境无法录音，请使用附件按钮选择音频文件。';return;
  }
  let stream:MediaStream|undefined;
  try {
    stream=await navigator.mediaDevices.getUserMedia({audio:true});
    if(disposed || recording.value) {stream.getTracks().forEach(t=>t.stop());return;}
    recorder=new MediaRecorder(stream,{mimeType:'audio/webm'});
    const parts:Blob[]=[];
    recorder.ondataavailable=e=>parts.push(e.data);
    recorder.onstop=()=>{
      window.clearTimeout(timer);recording.value=false;stream?.getTracks().forEach(t=>t.stop());
      if(!disposed) emit('add',[new File(parts,'语音输入.webm',{type:'audio/webm'})]);
    };
    recorder.start();recording.value=true;timer=window.setTimeout(()=>recorder?.stop(),120000);
  } catch {stream?.getTracks().forEach(t=>t.stop());notice.value='无法录音，请检查麦克风权限或添加音频文件。';}
}
onUnmounted(()=>{disposed=true;cancelOptimization();window.clearTimeout(timer);if(recorder?.state==='recording') recorder.stop();});
const { settings } = useSettingsStore();
const input = ref<HTMLTextAreaElement>();
const composing = ref(false);
const value = computed({ get: () => props.modelValue, set: value => emit('update:modelValue', value) });
const shortcut = computed(() => settings.chat.sendShortcut === 'ctrl-enter' ? 'Ctrl / ⌘ + Enter 发送，Shift + Enter 换行' : 'Enter 发送，Shift + Enter 换行');
function resize() { if (input.value) { input.value.style.height = 'auto'; input.value.style.height = `${Math.min(Math.max(input.value.scrollHeight, 64), 220)}px`; } }
function keydown(event: KeyboardEvent) {
  if (event.isComposing || composing.value || event.key !== 'Enter' || event.shiftKey) return;
  if (settings.chat.sendShortcut !== 'ctrl-enter' || event.ctrlKey || event.metaKey) {event.preventDefault();submit();}
}
const canSubmit=computed(()=>!optimizing.value&&!checkingSearch.value&&!props.sending&&!props.submitting&&!props.blocked&&!recording.value&&(!!value.value.trim()||(!props.image&&!!props.editingImage)));
function submit() { if(canSubmit.value){cancelOptimization();emit('send');} }
function focus() { input.value?.focus(); }
watch(() => props.modelValue, text => {if(optimizing.value||text!==undo.value?.after)cancelOptimization();nextTick(resize);});
onMounted(resize);
defineExpose({ focus });
</script>
<template>
  <form class="chat-composer-modern" :class="{dragging}" :aria-busy="sending || submitting || checkingSearch" @submit.prevent="submit" @paste="paste" @drop="drop" @dragover="e=>{if(e.dataTransfer?.types.includes('Files')){e.preventDefault();dragging=true;}}" @dragleave="dragging=false">
    <slot />
    <div v-if="undo || optimizing" class="optimization-actions" role="status">
      <span v-if="optimizing">正在优化提示词…</span>
      <button v-else-if="undo && value===undo.after" type="button" @click="restore">撤销优化</button>
    </div>
    <small v-if="web&&!image">联网时会将当前问题的关键词发送给搜索服务，请勿输入隐私或凭证。</small>
    <small v-if="notice || dragging || recording" role="status">{{ dragging?'松开添加附件':recording?'正在录音，再次点击麦克风结束':notice }} <RouterLink v-if="searchSetup" to="/settings?section=search">打开联网搜索设置</RouterLink></small>
    <textarea ref="input" v-model="value" rows="2" :maxlength="image ? 8000 : 32000" :placeholder="image ? '描述想要的图片或编辑要求…' : '有什么学习问题？尽管问我……'" :aria-label="image ? '图片描述' : '学习问题'" @keydown="keydown" @compositionstart="composing = true" @compositionend="composing = false"></textarea>
    <div class="composer-toolbar">
      <div class="composer-tools">
        <template v-if="!demo">
          <slot name="knowledge" />
          <input ref="picker" hidden type="file" multiple :accept="accept" @change="pick" />
          <button class="composer-tool icon-only" type="button" :disabled="submitting" title="添加附件，也可粘贴或拖放" aria-label="添加附件" @click="picker?.click()"><AppIcon name="paperclip" :size="19" /></button>
          <button class="composer-tool" type="button" :disabled="sending || submitting || optimizing" :aria-pressed="image" title="图片创作" @click="emit('create')"><AppIcon name="image" :size="18" />图片创作<AppIcon v-if="image" name="close" :size="13" /></button>
          <slot v-if="!image" name="agent" />
          <button v-if="!image" type="button" class="composer-tool" :disabled="submitting||checkingSearch" :aria-busy="checkingSearch" :aria-pressed="web" title="联网搜索" @click="toggleSearch"><AppIcon name="globe" :size="17"/>联网搜索</button>
          <label v-if="!image && levels?.length" class="composer-tool effort-picker"><AppIcon name="brain" :size="17"/>思考强度
            <select v-model="effort" :disabled="submitting" aria-label="思考强度"><option value="">自动</option><option v-for="level in levels" :key="level" :value="level">{{effortLabels[level]}}</option></select>
          </label>
          <button v-if="image && configurable" class="composer-tool icon-only" type="button" :disabled="submitting" aria-label="图片设置" title="图片设置" @click="emit('options')"><AppIcon name="settings" :size="18" /></button>
        </template>
      </div>
      <div class="composer-submit-tools">
        <button v-if="!demo" type="button" class="composer-tool icon-only" title="优化提示词" aria-label="优化提示词" :aria-busy="optimizing" :disabled="optimizing||submitting||sending||!value.trim()" @click="optimize()"><AppIcon :name="optimizing?'clock':'wand'" :size="18"/></button>
        <button v-if="!demo" class="composer-tool icon-only" type="button" :aria-pressed="recording" :disabled="submitting" title="语音输入" aria-label="语音输入" @click="voice"><AppIcon :name="recording?'stop':'mic'" :size="19" /></button>
        <button v-if="sending" class="stop-button" type="button" title="停止生成" aria-label="停止生成" @click="emit('stop')"><span></span></button>
        <button v-else class="send-button-modern" type="submit" :disabled="!canSubmit" :title="shortcut" aria-label="发送消息"><AppIcon name="arrow-up" :size="20" /></button>
      </div>
    </div>
  </form>
</template>
<style scoped>
.effort-picker select{color:inherit;background:var(--surface);border:0;font:inherit;cursor:pointer}
.effort-picker select:disabled{color:var(--text-muted);cursor:not-allowed}
.optimization-actions{display:grid;gap:8px;font-size:var(--font-size-sm);color:var(--text-soft)}
.optimization-actions button{border:0;background:transparent;color:var(--text-brand);cursor:pointer}
</style>
