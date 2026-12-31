import { apiRequest } from '@/shared/api/client';
import type { ImageParameters } from '@/modules/provider/types/provider.types';
import { cleanParameters } from '@/modules/provider/utils/routing';

export interface ImageRequest {
  modelConfigId: string; conversationId?: string; prompt:string; parameters:ImageParameters;
  testRequest?:boolean; confirmed?:boolean;
}
export interface GeneratedFile { id:string; url:string; mime:string; width:number; height:number; revisedPrompt?:string }
export interface ImageTask extends ImageRequest {
  id:string; modelName:string; protocol:string; endpoint:string; createdAt:string; latencyMs?:number;
  status:'PENDING'|'RUNNING'|'SUCCEEDED'|'FAILED'|'UNKNOWN'|'CANCELLED'; errorCode?:string; errorMessage?:string;
  images:GeneratedFile[]; usage:Record<string, number>;
}
export interface References { files:File[]; mask?:File }
export const imageApi = {
  submit(data: ImageRequest, refs?:References) {
    const payload=JSON.stringify({ ...data, parameters:cleanParameters(data.parameters) });
    if(!refs) return apiRequest<ImageTask>('/ai/images/generations',{method:'POST',body:payload});
    if(!refs.files.length) throw new Error('编辑图片需要至少一张参考图');
    const body=new FormData();
    body.append('request',new Blob([payload],{type:'application/json'}));
    for(const file of refs.files) body.append('image',file);
    if(refs.mask) body.append('mask',refs.mask);
    return apiRequest<ImageTask>('/ai/images/edits',{method:'POST',body});
  },
  get:(id:string) => apiRequest<ImageTask>(`/ai/images/tasks/${id}`),
  cancel:(id:string) => apiRequest<ImageTask>(`/ai/images/tasks/${id}/cancel`,{method:'POST'})
};
