import { apiRequest } from '@/shared/api/client';
import type { ModelProvider, ModelConfig, ProviderConnectionResult, ModelType, ModelRouting, ModelCapability, ReasoningReport } from '../types/provider.types';

type ServerProvider = Omit<ModelProvider, 'protocol' | 'logo' | 'custom'> & { providerType: string; endpointType: ModelProvider['protocol'] };
type ServerModel = { id: string; providerId: string; modelId: string; displayName: string; modelType: string; enabled: boolean; supportsStreaming: boolean | null; supportsVision: boolean | null; supportsTools: boolean | null; supportsReasoning: boolean | null; contextWindow?: number; maxOutputTokens?: number; temperature?: number; topP?: number; createdAt: string; updatedAt: string };
type ServerModelView = { config: ServerModel & { routing:ModelRouting }; isDefault: boolean; defaultImage?:boolean };
export type RemoteModel = { id: string; ownedBy: string; modelType: string; source: string; routing: ModelRouting };
const request = <T>(path: string, method = 'GET', body?: unknown) => apiRequest<T>(`/ai${path}`, { method, ...(body === undefined ? {} : { body: JSON.stringify(body) }), signal: AbortSignal.timeout(200000) });
export function providerFromServer(p: ServerProvider): ModelProvider { return { ...p, protocol: p.endpointType, presetId: p.providerType, logo: p.name.slice(0, 1), custom: p.providerType === 'custom' }; }
function modelFromServer({ config: m, isDefault, defaultImage }: ServerModelView): ModelConfig {
  const type = m.modelType.toLowerCase();
  const labels: Record<string,ModelCapability> = { TEXT_OUTPUT:'text', STREAMING:'streaming', TOOL_CALLING:'tool-calling', REASONING:'reasoning', STRUCTURED_OUTPUT:'structured-output' };
  const capabilities = m.routing.capabilities.flatMap(c => labels[c] ? [labels[c]] : []);
  if(m.supportsVision || m.routing.capabilities.includes('VISION')) capabilities.push('vision');
  return { ...m, types: [(type === 'audio' ? 'asr' : type) as ModelType], capabilities, isDefault, defaultImage };
}
export function providerBody(p: Partial<ModelProvider>, apiKey?: string) { return { name: p.name, providerType: p.presetId || 'custom', baseUrl: p.baseUrl, endpointType: p.protocol, enabled: p.enabled, timeoutMs: p.timeoutMs, defaultHeaders:p.defaultHeaders, requestSettings:p.requestSettings, ...(apiKey ? { apiKey } : {}) }; }
export function modelBody(m: Partial<ModelConfig>) {
  return { providerId: m.providerId, modelId: m.modelId, displayName: m.displayName, modelType: (m.types?.[0] || 'chat').toUpperCase(), enabled: m.enabled, supportsStreaming: m.capabilities?.includes('streaming') ?? null, supportsVision: m.capabilities?.includes('vision') ?? null, supportsTools: m.capabilities?.includes('tool-calling') ?? null, supportsReasoning: m.capabilities?.includes('reasoning') ?? null, contextWindow: m.contextWindow || null, maxOutputTokens: m.maxOutputTokens || null, temperature: m.temperature ?? null, topP: m.topP ?? null };
}
export const providerApi = {
  reasoningTest:(id:string,method='GET')=>request<ReasoningReport|null>(`/models/${id}/reasoning-test`,method),
  list: async () => (await request<ServerProvider[]>('/providers')).map(providerFromServer),
  models: async () => (await request<ServerModelView[]>('/models')).map(modelFromServer),
  save: async (p: Partial<ModelProvider>, key?: string) => providerFromServer(await request<ServerProvider>(`/providers${p.id ? `/${p.id}` : ''}`, p.id ? 'PUT' : 'POST', providerBody(p, key))),
  remove: (id: string) => request<void>(`/providers/${id}`, 'DELETE'),
  saveModel: (m: Partial<ModelConfig>) => request<ServerModel>(`/models${m.id ? `/${m.id}` : ''}`, m.id ? 'PUT' : 'POST', { ...modelBody(m), routing:m.routing, defaultImage:m.enabled ? m.defaultImage : false }),
  removeModel: (id: string) => request<void>(`/models/${id}`, 'DELETE'),
  setDefault: (id: string) => request<void>('/models/default', 'PUT', { modelConfigId: id }),
  remote: (id: string) => request<RemoteModel[]>(`/providers/${id}/remote-models`),
  importModels: (providerId: string, modelIds: string[]) => request<ServerModelView[]>('/models/import', 'POST', { providerId, modelIds }),
  testModel: (id: string) => request<ProviderConnectionResult>(`/models/${id}/test`, 'POST')
};
export function testProviderConnection(provider: ModelProvider): Promise<ProviderConnectionResult> { return request(`/providers/${provider.id}/test`, 'POST'); }
export function saveProviderSecret(provider: ModelProvider, apiKey: string) { return providerApi.save(provider, apiKey); }
