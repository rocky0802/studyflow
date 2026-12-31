<script setup lang="ts">
import { formatBusinessTime } from '../../../shared/utils/businessTime';
import { computed, onMounted, onUnmounted, ref } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import { providerApi } from '../api/provider.api';
import { useProviderStore } from '../stores/provider.store';
import type { ModelConfig, ReasoningReport } from '../types/provider.types';
import { effortLabels } from '../utils/routing';

const props=defineProps<{model:ModelConfig}>();
const emit=defineEmits<{close:[]}>();
const store=useProviderStore();
const report=ref<ReasoningReport|null>(null);
const busy=ref(false), error=ref(''), now=ref(Date.now());
const running=computed(()=>report.value?.status==='RUNNING');
const status={RUNNING:'正在测试',FAILED:'测试失败',CANCELLED:'已取消',COMPLETED:'测试结束'};
const results={ACCEPTED:'参数已接受，实际效果未验证',EVIDENCE:'观察到推理数据',REJECTED:'参数被拒绝',FAILED:'请求失败'};
const tokens=computed(()=>report.value?.steps.filter(s=>s.effort && !s.stream && s.usage?.reasoningTokens!=null).map(s=>s.usage!.reasoningTokens) ?? []);
function label(key?:string|null){
  if(!key || key==='baseline')return '普通请求';
  return key.startsWith('stream:') ? `流式 · ${effortLabels[key.slice(7)]}` : effortLabels[key];
}
let closed=false, timer:number, clock:number;
async function load(method='GET'){
  if(busy.value)return;
  clearTimeout(timer);
  busy.value=true;error.value='';
  try {
    const next=await providerApi.reasoningTest(props.model.id,method);
    if(closed)return;
    report.value=next;
    if(running.value)timer=window.setTimeout(()=>load(),1200);
    else if(next)await store.refresh();
  }catch(e){error.value=e instanceof Error ? e.message : '测试状态获取失败';}
  finally{busy.value=false;}
}
onMounted(()=>{clock=window.setInterval(()=>now.value=Date.now(),500);void load();});
onUnmounted(()=>{closed=true;clearTimeout(timer);clearInterval(clock);});
</script>
<template>
  <div v-overlay="() => emit('close')" class="provider-modal-backdrop">
    <section class="provider-dialog reasoning-test" role="dialog" aria-modal="true" aria-labelledby="probe-title">
      <header class="dialog-header"><h2 id="probe-title">思考能力测试 · {{ model.displayName }}</h2>
        <button type="button" class="dialog-close" aria-label="关闭" @click="emit('close')"><AppIcon name="close" :size="18" /></button>
      </header>
      <div class="dialog-form">
        <p>将向当前供应商发送最多 7 项真实测试，重试另计，可能产生费用。关闭窗口后测试仍会继续。</p>
        <template v-if="report">
          <strong>{{ report.model }} · {{ report.protocol }} · {{ formatBusinessTime(report.startedAt) }}</strong>
          <div role="status">{{ status[report.status] }} · {{ ((running ? Math.max(0,now-report.startedAt) : report.elapsedMs)/1000).toFixed(1) }} 秒
            <template v-if="running"> · {{ label(report.current) }} · 重试 {{ report.retries }} 次</template>
          </div>
          <small>推理 Token 统计：{{ report.steps.some(s=>s.usage?.reasoningTokens!=null)?'已返回':'未知' }} · 公开推理摘要：{{ report.steps.some(s=>s.summaryObserved)?'已返回':'未知' }}</small>
          <div class="table-wrap" v-if="report.steps.length">
            <table>
              <thead><tr><th>项目 / 参数</th><th>HTTP</th><th>首字 / 总耗时 (ms)</th><th>输入 / 输出 / 推理 Token</th><th>重试</th><th>结果</th></tr></thead>
              <tbody><tr v-for="step in report.steps" :key="`${step.effort}-${step.stream}`">
                <td>{{ step.stream ? '流式 · ' : '' }}{{ label(step.effort) }}<code>{{ JSON.stringify(step.parameters) }}</code></td>
                <td>{{ step.httpStatus ?? '未提供' }}</td><td>{{ step.firstTextMs ?? '未提供' }} / {{ step.elapsedMs }}</td>
                <td>{{ step.usage?.promptTokens ?? '未提供' }} / {{ step.usage?.completionTokens ?? '未提供' }} / {{ step.usage?.reasoningTokens ?? '未提供' }}</td>
                <td>{{ step.retries }}</td><td>{{ !step.effort && step.result==='ACCEPTED' ? '接口连通' : results[step.result] }} {{ step.error }}</td>
              </tr></tbody>
            </table>
          </div>
          <p v-if="report.steps.some(s=>s.effort==='none' && ((s.usage?.reasoningTokens ?? 0)>0 || s.summaryObserved))" role="alert">关闭档仍返回推理数据，不能确认上游实际关闭了推理。</p>
          <small v-if="tokens.length>1">不同档位返回的推理 Token 数{{ new Set(tokens).size>1 ? '有差异' : '相同' }}，单次采样不能证明因果关系。</small>
          <small>HTTP 成功或观察到推理数据均不能证明指定强度生效，中转站可能忽略参数。非流式响应无法测量首字时间。</small>
          <p v-if="report.error" role="alert">{{ report.error }}</p>
        </template>
        <p v-if="error" role="alert">{{ error }}</p>
      </div>
      <footer class="dialog-actions">
        <button v-if="error" class="secondary-button" :disabled="busy" @click="load()">刷新状态</button>
        <button v-if="running" class="secondary-button" :disabled="busy" @click="load('DELETE')">取消测试</button>
        <button v-else class="primary-button" :disabled="busy || !model.enabled || !store.selectedProvider?.enabled" @click="load('POST')">{{ busy ? '请求中…' : '开始测试' }}</button>
      </footer>
    </section>
  </div>
</template>
<style scoped>
.provider-dialog.reasoning-test{width:min(960px,94vw);max-height:90dvh;overflow:auto}
.dialog-form{font-size:var(--font-size-helper);overflow-wrap:anywhere}.table-wrap{overflow:auto}
table{border-collapse:collapse;width:100%;min-width:690px;text-align:left;font-variant-numeric:tabular-nums}
th,td{padding:9px 6px;border-bottom:1px solid var(--border);vertical-align:top}
code{display:block;max-width:205px;white-space:normal;font-size:var(--font-size-label)}small,code{color:var(--text-muted)}
</style>
