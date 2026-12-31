<script setup lang="ts">
import { ref, watch } from 'vue';
import { learning, type Kind, type Resource, type ResourceOption } from './api';
const model = defineModel<Resource[]>({ required: true });
const props = defineProps<{ initial?: ResourceOption[] }>();
const labels = { BASE: '知识库', DOCUMENT: '资料', NOTE: '笔记' };
const kind = ref<Kind>('BASE');
const query = ref('');
const open = ref(false);
const pending = ref(false);
const error = ref('');
const options = ref<ResourceOption[]>([]);
const key = (r: Resource) => `${r.kind}:${r.id}`;
const names = new Map((props.initial ?? []).map(r => [key(r), r.label]));
watch([kind, query, open], ([type, keyword, visible], _, cleanup) => {
  if (!visible) return;
  let live = true;
  pending.value = true; error.value = ''; options.value = [];
  const timer = window.setTimeout(async () => {
    try { const items = await learning.resources(type, keyword); if (live) options.value = items; }
    catch (e) { if (live) error.value = (e as Error).message; }
    finally { if (live) pending.value = false; }
  }, 230);
  cleanup(() => { live = false; window.clearTimeout(timer); });
});
function add(r: ResourceOption) {
  if (model.value.length >= 15 || model.value.some(v => key(v) === key(r))) return;
  names.set(key(r), r.label);
  model.value = [...model.value, { kind: r.kind, id: r.id }];
}
</script>

<template>
  <details class="learn-resources" @toggle="open = ($event.currentTarget as HTMLDetailsElement).open">
    <summary>关联学习资源（{{ model.length }}/15）</summary>
    <div class="learn-row">
      <select v-model="kind" aria-label="资源类型"><option v-for="(label, value) in labels" :key="value" :value="value">{{ label }}</option></select>
      <input v-model="query" maxlength="200" placeholder="搜索资源" aria-label="搜索资源" />
    </div>
    <p v-if="error" role="alert">{{ error }} <button type="button" @click="open = false; $nextTick(() => open = true)">重试</button></p>
    <p v-else-if="pending" role="status">加载资源…</p>
    <p v-else-if="!options.length">没有匹配资源</p>
    <div v-else class="learn-resource-results">
      <button v-for="item in options" :key="key(item)" type="button" :disabled="model.length >= 15 || model.some(v => key(v) === key(item))" @click="add(item)">+ {{ item.label }}</button>
    </div>
  </details>
  <div v-if="model.length" class="learn-row">
    <button v-for="item in model" :key="key(item)" class="learn-chip" type="button" :aria-label="`移除${names.get(key(item)) || labels[item.kind]}`"
      @click="model = model.filter(v => key(v) !== key(item))">{{ names.get(key(item)) || labels[item.kind] }} ×</button>
  </div>
</template>
