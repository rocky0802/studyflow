import { computed, ref } from 'vue';
import { defineStore } from 'pinia';
import { providerPresets } from '../constants/provider-presets';
import type { ModelConfig, ModelProvider, ProviderConnectionResult } from '../types/provider.types';
import { providerApi, saveProviderSecret, testProviderConnection, type RemoteModel } from '../api/provider.api';

export const useProviderStore = defineStore('studyflow-provider', () => {
  const providers = ref<ModelProvider[]>([]);
  const models = ref<ModelConfig[]>([]);
  const selectedProviderId = ref('');
  const testState = ref<'idle' | 'testing' | 'done'>('idle');
  const lastTest = ref<ProviderConnectionResult | null>(null);
  const error = ref('');
  const busy = ref(false);
  const remoteModels = ref<RemoteModel[]>([]);
  const selectedProvider = computed(() => providers.value.find(p => p.id === selectedProviderId.value));
  const selectedModels = computed(() => models.value.filter(m => m.providerId === selectedProviderId.value));
  let owner = '';
  let epoch = 0;
  let pending: Promise<void> | undefined;
  async function refresh() {
    const scope = epoch;
    const [p, m] = await Promise.all([providerApi.list(), providerApi.models()]);
    if (scope !== epoch) return;
    providers.value = p; models.value = m;
    if (!p.some(item => item.id === selectedProviderId.value)) selectedProviderId.value = p[0]?.id || '';
  }
  function reset() { epoch++; owner = ''; pending = undefined; providers.value = []; models.value = []; selectedProviderId.value = ''; error.value = ''; remoteModels.value = []; lastTest.value = null; busy.value = false; testState.value = 'idle'; }
  async function initialize() {
    const token = localStorage.getItem('token') || '';
    if (!token) { reset(); return; }
    if (owner !== token) { reset(); owner = token; }
    if (pending) return pending;
    const scope = epoch;
    pending = refresh().catch(cause => { if (scope === epoch) error.value = cause instanceof Error ? cause.message : '模型配置加载失败'; }).finally(() => { if (scope === epoch) pending = undefined; });
    return pending;
  }
  async function run(action: () => Promise<void>) {
    if (busy.value) return false;
    const scope = epoch; busy.value = true; error.value = '';
    try { await action(); if (scope !== epoch) return false; await refresh(); return true; }
    catch (cause) { if (scope === epoch) error.value = cause instanceof Error ? cause.message : '操作失败，请重试'; return false; }
    finally { if (scope === epoch) busy.value = false; }
  }
  function addPreset(presetId: string) {
    const preset = providerPresets.find(p => p.id === presetId); if (!preset) return Promise.resolve(false);
    return run(async () => { const p = await providerApi.save({ name: preset.name, presetId, protocol: preset.protocol, baseUrl: preset.baseUrl, enabled: true, timeoutMs: 30000 }); selectedProviderId.value = p.id; });
  }
  function addCustom(name: string, protocol: ModelProvider['protocol'], baseUrl: string) { return run(async () => { const p = await providerApi.save({ name, protocol, baseUrl, enabled: true, timeoutMs: 30000 }); selectedProviderId.value = p.id; }); }
  function updateProvider(patch: Partial<ModelProvider>) { const p = selectedProvider.value; return p ? run(async () => { await providerApi.save({ ...p, ...patch }); }) : Promise.resolve(false); }
  function saveSecret(apiKey: string) { const p = selectedProvider.value; return p ? run(async () => { await saveProviderSecret(p, apiKey); }) : Promise.resolve(false); }
  function removeProvider(id: string) { return run(async () => { await providerApi.remove(id); }); }
  function addModel(m: Omit<ModelConfig, 'id' | 'providerId' | 'createdAt' | 'updatedAt'>) { const providerId = selectedProviderId.value;return run(async () => { const saved = await providerApi.saveModel({ ...m, providerId }); if (m.isDefault) await providerApi.setDefault(saved.id); }); }
  function updateModel(id: string, patch: Partial<ModelConfig>) { const m = models.value.find(item => item.id === id);return m ? run(async () => { await providerApi.saveModel({ ...m, ...patch }); if (patch.isDefault) await providerApi.setDefault(id); }) : Promise.resolve(false); }
  function removeModel(id: string) { return run(async () => { await providerApi.removeModel(id); }); }
  async function testSelectedProvider() {
    const p = selectedProvider.value; if (!p || testState.value === 'testing') return;
    testState.value = 'testing'; lastTest.value = null; const scope = epoch;
    try { const result = await testProviderConnection(p); if (scope === epoch) lastTest.value = result; }
    catch (cause) { if (scope === epoch) error.value = cause instanceof Error ? cause.message : '连接测试失败'; }
    finally { if (scope === epoch) testState.value = 'done'; }
  }
  async function discover() { const p = selectedProvider.value; if (!p) return false;return run(async () => { remoteModels.value = await providerApi.remote(p.id); }); }
  function importModels(ids: string[]) { const id = selectedProviderId.value; return run(async () => { await providerApi.importModels(id, ids); remoteModels.value = []; }); }
  function testModel(id: string) { return run(async () => { lastTest.value = await providerApi.testModel(id); testState.value = 'done'; }); }
  return { providers, models, selectedProviderId, selectedProvider, selectedModels, testState, lastTest, error, busy, remoteModels, initialize, reset, refresh, addPreset, addCustom, updateProvider, removeProvider, saveSecret, addModel, updateModel, removeModel, testSelectedProvider, discover, importModels, testModel };
});
