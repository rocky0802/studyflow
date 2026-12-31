<script setup lang="ts">
import { computed, ref } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import { useProviderStore } from '../stores/provider.store';
const emit = defineEmits<{ close: [] }>();
const store = useProviderStore();
const keyword = ref('');
const selected = ref<string[]>([]);
const filtered = computed(() => store.remoteModels.filter(m => m.id.toLowerCase().includes(keyword.value.trim().toLowerCase())));
async function submit() { if (await store.importModels(selected.value)) emit('close'); }
</script>
<template>
<div v-overlay="() => { if (!store.busy) emit('close'); }" class="provider-modal-backdrop">
<section class="provider-dialog" role="dialog" aria-modal="true" aria-labelledby="remote-models-title">
<header class="dialog-header">
<div>
<h2 id="remote-models-title">发现远程模型</h2>
<p>已发现不代表可调用，导入后请单独测试；已有配置会保留。</p>
</div>
<button type="button" class="dialog-close" aria-label="关闭远程模型" :disabled="store.busy" @click="emit('close')"><AppIcon name="close" :size="18" /></button>
</header>
<div class="dialog-form">
<input v-model="keyword" placeholder="搜索远程模型" aria-label="搜索远程模型" />
<p v-if="store.error" role="alert">{{ store.error }}</p>
<div class="remote-model-options">
<label v-for="m in filtered" :key="m.id" class="checkbox-line">
<input v-model="selected" type="checkbox" :value="m.id" :disabled="store.busy || (!selected.includes(m.id) && selected.length >= 200)" />{{ m.id }} · {{ m.modelType }} · {{ m.source === 'METADATA' ? '上游声明' : m.source === 'REGISTRY' ? '本地登记' : m.source === 'NAME' ? '名称推断' : '待配置' }}</label>
<p v-if="!filtered.length">没有发现匹配模型，可关闭后手动添加。</p>
</div>
</div>
<footer class="dialog-actions">
<button class="secondary-button" :disabled="store.busy" @click="emit('close')">取消</button>
<button class="primary-button" :disabled="!selected.length || store.busy" @click="submit">{{ store.busy ? '导入中…' : `导入 ${selected.length} 个模型` }}</button>
</footer>
</section>
</div>
</template>
<style scoped>.remote-model-options{display:grid;gap:12px;max-height:48vh;overflow:auto;overflow-wrap:anywhere}.dialog-header p{font-size:var(--font-size-label);color:var(--text-muted);line-height:1.8}</style>
