import { apiRequest, apiDownload } from '@/shared/api/client';
import { upload, type Attachment } from '@/modules/chat/api/attachments.api';
import type { KnowledgeBase, RetrievalResult, KnowledgeCreatePayload, KnowledgeDocument, KnowledgeStatistics, Page, Chunk } from '../types/knowledge.types';

const root='/knowledge-bases';
const doc=(id:string)=>`/knowledge-documents/${encodeURIComponent(id)}`;
const write=<T=void>(path:string,method:string,data?:unknown)=>apiRequest<T>(path,{method,body:JSON.stringify(data)});
export interface Source {sourceType?:string;sourceId?:string;name?:string;extractedText?:string}
export const textFile=(title:string,text:string)=>new File([text],`${title.trim().replace(/[<>:"/\\|?*\u0000-\u001f]/g,'_').slice(0,100)||'学习资料'}.md`,{type:'text/markdown'});
export const knowledgeApi={
  page:(params:Record<string,string>)=>apiRequest<Page<KnowledgeBase>>(`${root}?${new URLSearchParams(params)}`),
  async list() {
    const rows:KnowledgeBase[]=[];
    for(let page=1;;page++) {
      const result=await knowledgeApi.page({page:String(page),pageSize:'100'});rows.push(...result.items);
      if(!result.items.length || rows.length>=result.total) return rows;
    }
  },
  statistics:()=>apiRequest<KnowledgeStatistics>(`${root}/statistics`),
  events:()=>apiRequest<{id:string;title:string;createdAt:string}[]>(`${root}/events`),
  attachments:(offset=0)=>apiRequest<Attachment[]>(`${root}/attachments?offset=${offset}`),
  get:(id:string)=>apiRequest<KnowledgeBase>(`${root}/${encodeURIComponent(id)}`),
  save:(data:Partial<KnowledgeCreatePayload>&{pinned?:boolean},id?:string)=>write<KnowledgeBase>(id?`${root}/${id}`:root,id?'PATCH':'POST',data),
  remove:(id:string)=>write(`${root}/${id}`,'DELETE'),
  rebuild:(id:string)=>write(`${root}/${id}/reindex`,'POST'),
  documents:(id:string,params:Record<string,string>)=>apiRequest<Page<KnowledgeDocument>>(`${root}/${id}/documents?${new URLSearchParams(params)}`),
  document:(id:string)=>apiRequest<KnowledgeDocument>(doc(id)),
  checkIndex:(id:string)=>apiRequest<{indexVersion:string;expected:number;stored:number;vectors:number;consistent:boolean}>(`${doc(id)}/index-check`),
  ocrRecords:(page:number)=>apiRequest<KnowledgeDocument[]>(`${root}/ocr-records?page=${page}`),
  importSnapshot:(id:string,kind:'notes'|'ocr',source:string)=>write<KnowledgeDocument>(`${root}/${id}/imports/${kind}/${encodeURIComponent(source)}`,'POST'),
  chunks:(id:string,page:number)=>apiRequest<Page<Chunk>>(`${doc(id)}/chunks?page=${page}`),
  download:(id:string)=>apiDownload(`${doc(id)}/download`,AbortSignal.timeout(180000)),
  attach:(id:string,attachmentId:string,source:Source={})=>write<KnowledgeDocument>(`${root}/${id}/documents`,'POST',{attachmentId,...source}),
  batch:(id:string,attachmentIds:string[])=>write<KnowledgeDocument[]>(`${root}/${id}/documents/batch`,'POST',{attachmentIds}),
  async upload(id:string,file:File,progress=(n:number)=>{void n;},source:Source={},signal=new AbortController().signal) {
    const item=await upload(file,signal,progress);
    if(item.status==='AUDIO_PENDING') throw new Error('请先选择转录模型处理音频');
    return knowledgeApi.attach(id,item.id,source);
  },
  rename:(id:string,name:string)=>write(doc(id),'PATCH',{name}),
  removeDocument:(id:string)=>write(doc(id),'DELETE'),
  action:(file:KnowledgeDocument,action:string)=>write(`${['cancel','retry'].includes(action)?'/knowledge-tasks/'+file.id:doc(file.id)}/${action}?version=${file.indexVersion}`,'POST'),
  retrieve:(id:string,params:object)=>apiRequest<RetrievalResult>(`${root}/${id}/retrieve`,{method:'POST',body:JSON.stringify(params),signal:AbortSignal.timeout(150000)})
};
