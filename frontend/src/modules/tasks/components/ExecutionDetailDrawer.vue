<script setup lang="ts">
import AppIcon from '@/shared/components/AppIcon.vue';
import { timeZoneLabel, formatBusinessTime } from '@/shared/utils/businessTime';
import { executionLabels, triggerLabels, type TaskExecution } from '../types/tasks';
import { deliveryLabel, notificationResultLabel } from '../../notification/utils/notification.utils';
defineProps<{ execution: TaskExecution }>();
const emit = defineEmits<{ close: []; rerun: [id: string] }>();
</script>
<template>
  <Teleport to="body">
    <div v-overlay="() => emit('close')" class="task-overlay">
      <section class="task-drawer task-execution-drawer" role="dialog" aria-modal="true" aria-label="执行详情">
        <header class="task-drawer-head">
          <div><p>EXECUTION DETAIL</p><h2>执行详情</h2></div>
          <button class="task-icon-button" type="button" aria-label="关闭" @click="emit('close')"><AppIcon name="close" /></button>
        </header>
        <div class="task-drawer-body">
          <div class="execution-detail-title">
            <span class="task-status" :class="`status-${execution.status}`">{{ executionLabels[execution.status] }}</span>
            <h3>{{ execution.taskName }}</h3><p>{{ timeZoneLabel(execution.timezone) }}</p>
          </div>
          <dl class="execution-meta">
            <div><dt>触发方式</dt><dd>{{ triggerLabels[execution.triggerType] }}</dd></div>
            <div><dt>执行 ID</dt><dd>{{ execution.id }}</dd></div>
            <div v-if="execution.logicalId"><dt>逻辑实例</dt><dd>{{ execution.logicalId }}</dd></div>
            <div><dt>计划执行</dt><dd>{{ formatBusinessTime(execution.scheduledAt, 'full', execution.timezone) }}</dd></div>
            <div><dt>实际开始</dt><dd>{{ formatBusinessTime(execution.startedAt, 'full', execution.timezone) }}</dd></div>
            <div><dt>实际结束</dt><dd>{{ formatBusinessTime(execution.finishedAt, 'full', execution.timezone) }}</dd></div>
            <div><dt>重试次数</dt><dd>{{ execution.retryCount ?? 0 }}</dd></div>
            <div><dt>Trace ID</dt><dd>{{ execution.traceId || '—' }}</dd></div>
            <div><dt>执行耗时</dt><dd>{{ execution.duration != null ? `${(execution.duration / 1000).toFixed(1)} 秒` : '—' }}</dd></div>
            <div><dt>使用模型</dt><dd>{{ execution.modelName || '—' }}</dd></div>
            <div><dt>Token 消耗</dt><dd>{{ execution.totalTokens != null ? `${execution.totalTokens}（输入 ${execution.promptTokens ?? '未知'} / 输出 ${execution.completionTokens ?? '未知'}）` : '—' }}</dd></div>
          </dl>
          <section class="execution-output"><h3>执行结果</h3><pre v-if="execution.output">{{ execution.output }}</pre><p v-if="execution.errorMessage" class="execution-error">{{ execution.errorMessage }}</p><p v-else-if="!execution.output">没有输出内容</p></section>
          <section class="execution-output"><h3>通知记录</h3><p>{{ notificationResultLabel(execution.notificationResult) }}</p>
            <p v-if="execution.notificationId">消息 ID：{{ execution.notificationId }}</p>
            <p v-if="execution.notificationCreatedAt">创建时间：{{ formatBusinessTime(execution.notificationCreatedAt, 'full', execution.timezone) }}</p>
            <p v-if="execution.emailState">邮件：{{ deliveryLabel('email', execution.emailState, execution.emailSentAt) }}</p>
            <p v-if="execution.qqState">QQ：{{ deliveryLabel('qq', execution.qqState, execution.qqSentAt) }}</p>
          </section>
        </div>
        <footer class="task-drawer-foot">
          <button class="task-button task-button-quiet" type="button" @click="emit('close')">关闭</button>
          <button v-if="execution.taskType !== 'weekly_report'" class="task-button task-button-primary" type="button" @click="emit('rerun', execution.taskId)">重新执行</button>
        </footer>
      </section>
    </div>
  </Teleport>
</template>
