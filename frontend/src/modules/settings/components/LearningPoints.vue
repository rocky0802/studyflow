<script setup lang="ts">
import { onMounted, onUnmounted, ref } from 'vue';
import { storageKeys } from '@/shared/constants/storageKeys';
import { getPoints } from '../api/settings.api';

const props = defineProps<{ kind: 'audio' | 'document'; id: string }>();
const labels = { EMPTY: '尚未整理', GENERATING: '正在整理…', READY: '整理完成', FAILED: '整理失败', UNAVAILABLE: '默认文本模型不可用' };
const result = ref<Awaited<ReturnType<typeof getPoints>>>();
const error = ref(''), busy = ref(false), expanded = ref(false);
const token = localStorage.getItem(storageKeys.accessToken);
let timer: number | undefined, disposed = false;
function active() {
  if (!disposed && token && token === localStorage.getItem(storageKeys.accessToken)) return true;
  window.clearTimeout(timer);
  result.value = undefined;
  error.value = '请重新登录后查看';
  return false;
}
async function load(generate = false) {
  window.clearTimeout(timer);
  if (!active() || busy.value || !expanded.value) return;
  busy.value = true;
  error.value = '';
  try {
    const next = await getPoints(props.kind, props.id, generate);
    if (!active()) return;
    result.value = next;
    if (expanded.value && next.status === 'GENERATING') timer = window.setTimeout(() => load(), 2500);
  } catch (e) {
    if (active()) error.value = e instanceof Error ? e.message : '知识点加载失败';
  } finally { busy.value = false; }
}
function toggle(event: Event) {
  expanded.value = (event.target as HTMLDetailsElement).open;
  void load();
}
onMounted(() => window.addEventListener('storage', active));
onUnmounted(() => { disposed = true; window.clearTimeout(timer); window.removeEventListener('storage', active); });
</script>
<template>
  <details class="learning-points" @toggle="toggle">
    <summary>{{ kind === 'audio' ? '课堂总结与复习重点' : '资料知识点' }}</summary>
    <small role="status">{{ busy ? '处理中…' : error || (result && labels[result.status]) }}</small>
    <button type="button" :disabled="busy" @click="load()">刷新</button>
    <button v-if="result && !['READY','GENERATING'].includes(result.status)" type="button" :disabled="busy" @click="load(true)">用默认文本模型整理</button>
    <p v-if="result?.status === 'READY'">{{ result.content }}</p>
  </details>
</template>
<style scoped>
.learning-points{width:100%;min-width:0;margin:10px 0;line-height:1.7;overflow-wrap:anywhere}
summary,button{cursor:pointer}summary{font-weight:600}button{background:none;color:inherit;border:0;text-decoration:underline;margin-left:8px}p{white-space:pre-wrap;max-height:45vh;overflow:auto}
</style>
