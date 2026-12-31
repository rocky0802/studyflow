import { apiRequest, baseUrl } from '@/shared/api/client';
import { storageKeys } from '@/shared/constants/storageKeys';

export type Status='PENDING'|'UPLOADING'|'UPLOADED'|'PARSING'|'AUDIO_PENDING'|'READY'|'FAILED'|'UNSUPPORTED';
export interface Attachment { id:string; name:string; mime:string; size:number; status:Status; notice?:string }
export interface Limits { image:number; document:number; audio:number; count:number; extensions:string[] }
export const path='/chat/attachments';
export const limits=()=>apiRequest<Limits>(`${path}/limits`);
export const status=(id:string,signal:AbortSignal)=>apiRequest<Attachment>(`${path}/${id}`,{signal});
export const discard=(id:string)=>apiRequest(`${path}/${id}`,{method:'DELETE'}).catch(()=>undefined);
export const transcribe=(id:string,model:string)=>apiRequest<string>(`${path}/${id}/transcribe?modelConfigId=${encodeURIComponent(model)}`,{method:'POST',signal:AbortSignal.timeout(200000)});

export function upload(file:File,signal:AbortSignal,progress:(percent:number)=>void):Promise<Attachment> {
  return new Promise((resolve,reject)=>{
    const xhr=new XMLHttpRequest();
    xhr.open('POST',`${baseUrl}${path}?name=${encodeURIComponent(file.name)}`);
    xhr.setRequestHeader('Authorization',`Bearer ${localStorage.getItem(storageKeys.accessToken) || ''}`);
    xhr.setRequestHeader('Content-Type','application/octet-stream');
    xhr.responseType='json';xhr.timeout=180000;
    xhr.upload.onprogress=e=>{if(e.lengthComputable) progress(Math.floor(e.loaded/e.total*100));};
    xhr.onload=()=>{
      if(xhr.status>=200 && xhr.status<300 && xhr.response?.data?.id) resolve(xhr.response.data);
      else reject(new Error(xhr.response?.message || `附件上传失败（${xhr.status}）`));
    };
    xhr.onabort=xhr.onerror=xhr.ontimeout=()=>reject(new Error('上传中断或超时，请重试'));
    signal.addEventListener('abort',()=>xhr.abort(),{once:true});
    xhr.send(file);
  });
}
