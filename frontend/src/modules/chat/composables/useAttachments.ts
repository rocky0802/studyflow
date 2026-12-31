import { computed, onUnmounted, reactive, ref, watch, type Ref } from 'vue';
import * as api from '../api/attachments.api';

export interface DraftFile extends api.Attachment {
  file:File; key:string; progress:number; src?:string; mask:boolean; controller:AbortController; transcript?:string;
}
const signatures:Record<string,string[]>={png:['89504e470d0a1a0a'],jpg:['ffd8ff'],jpeg:['ffd8ff'],gif:['47494638'],pdf:['255044462d'],webm:['1a45dfa3']};
for(const ext of ['doc','xls','ppt']) signatures[ext]=['d0cf11e0a1b11ae1'];
for(const ext of ['docx','xlsx','pptx']) signatures[ext]=['504b0304'];
signatures.zip=['504b0304','504b0506'];signatures.rar=['526172211a0700','526172211a070100'];signatures['7z']=['377abcaf271c'];
async function validate(file:File,limits:api.Limits,mask:boolean) {
  const ext=file.name.split('.').pop()?.toLowerCase() || '';
  if(!file.size || !limits.extensions.includes(ext) || mask && ext!=='png') throw new Error('文件为空、格式不支持或遮罩不是 PNG');
  const image=['png','jpg','jpeg','webp','gif'].includes(ext);
  const audio=['mp3','wav','m4a','webm'].includes(ext);
  const max=image?limits.image:audio?limits.audio:limits.document;
  if(file.size>max) throw new Error(`文件不能超过 ${Math.round(max/1048576)} MB`);
  const bytes=new Uint8Array(await file.slice(0,4096).arrayBuffer());
  const head=Array.from(bytes.slice(0,16),x=>x.toString(16).padStart(2,'0')).join('');
  const ascii=new TextDecoder().decode(bytes);
  const valid=signatures[ext]?signatures[ext].some(s=>head.startsWith(s)):
    ext==='webp'?ascii.startsWith('RIFF') && ascii.startsWith('WEBP',8):
    ext==='wav'?ascii.startsWith('RIFF') && ascii.startsWith('WAVE',8):
    ['m4a','mp4','mov'].includes(ext)?head.slice(8,16)==='66747970':ext==='mp3'?ascii.startsWith('ID3') || head.startsWith('ff'):
    !bytes.includes(0) && !ascii.startsWith('%PDF-') && !ascii.startsWith('PK\x03\x04');
  if(!valid) throw new Error('文件内容与扩展名不符');
  return image;
}
export function transferFiles(data:DataTransfer|null) {
  const files=Array.from(data?.files || []);
  if(files.length) return files;
  return Array.from(data?.items || []).flatMap(item=>{
    const file=item.kind==='file'?item.getAsFile():null;return file?[file]:[];
  });
}
export function useAttachments(currentId:Ref<string>) {
  const drafts=new Map<string,DraftFile[]>();
  function bucket(id:string) {
    let list=drafts.get(id);
    if(!list) {list=reactive<DraftFile[]>([]);drafts.set(id,list);}
    return list;
  }
  const items=computed(()=>bucket(currentId.value));
  const error=ref('');
  let generation=0;
  watch(currentId,()=>{generation++;error.value='';},{flush:'sync'});
  let policy:Promise<api.Limits>|undefined;
  const blocked=computed(()=>items.value.some(a=>!['READY','UNSUPPORTED'].includes(a.status) || a.mime.startsWith('audio/') && !a.transcript));
  async function process(item:DraftFile,list=items.value) {
    const signal=item.controller.signal;
    try {
      const limits=await (policy??=api.limits().catch(e=>{policy=undefined;throw e;}));
      if(signal.aborted) return;
      if(list.indexOf(item)>=limits.count) throw new Error(`最多添加 ${limits.count} 个附件`);
      const image=await validate(item.file,limits,item.mask);
      if(signal.aborted) return;
      if(image && !item.src) item.src=URL.createObjectURL(item.file);
      Object.assign(item,{status:'UPLOADING'});
      const result=await api.upload(item.file,signal,n=>item.progress=n);
      if(signal.aborted) {void api.discard(result.id);return;}
      Object.assign(item,result);
      for(let attempt=0;item.status==='UPLOADED' || item.status==='PARSING';attempt++) {
        if(attempt>180) throw new Error('解析等待超时，请重试');
        await new Promise(resolve=>setTimeout(resolve,1000));if(signal.aborted) return;
        const updated=await api.status(item.id,AbortSignal.any([signal,AbortSignal.timeout(15000)]));
        if(signal.aborted) return;
        Object.assign(item,updated);
      }
    } catch(e) { if(!signal.aborted) {item.status='FAILED';item.notice=e instanceof Error?e.message:'附件处理失败';} }
  }
  async function add(files:File[],mask=false) {
    error.value='';
    const version=generation;
    for(const file of files) {
      const key=`${mask}:${file.name}:${file.size}:${file.lastModified}`;
      if(items.value.some(a=>a.key===key)) continue;
      const duplicates=items.value.filter(a=>a.file.size===file.size && a.mask===mask && a.file.name===file.name && file.type.startsWith('image/'));
      if(duplicates.length) {
        const previous=duplicates[0];
        try {
          let same=true;
          for(let start=0;start<file.size && same;start+=65536) {
            const [left,right]=await Promise.all([previous.file.slice(start,start+65536).arrayBuffer(),file.slice(start,start+65536).arrayBuffer()]);
            if(version!==generation || previous.controller.signal.aborted) return;
            const bytes=new Uint8Array(right);
            same=new Uint8Array(left).every((b,i)=>b===bytes[i]);
          }
          if(same) continue;
        } catch {error.value='无法读取附件，请重新选择';continue;}
      }
      if(mask) {const old=items.value.find(a=>a.mask);if(old) remove(old);}
      if(items.value.length>=20) {error.value='附件数量超过上限';break;}
      const item=reactive<DraftFile>({file,key,mask,id:'',name:file.name,mime:file.type,size:file.size,status:'PENDING',progress:0,controller:new AbortController()});
      items.value.push(item);void process(item);
    }
  }
  function retry(item:DraftFile) {
    if(item.id) void api.discard(item.id);
    item.controller.abort();item.controller=new AbortController();item.id='';item.progress=0;item.status='PENDING';item.notice='';void process(item);
  }
  function remove(item:DraftFile,sent=false,list=items.value) {
    item.controller.abort();if(item.src) URL.revokeObjectURL(item.src);
    if(!sent && item.id) void api.discard(item.id);
    const index=list.indexOf(item);if(index>=0) list.splice(index,1);
  }
  function clear(id:string) {
    const list=drafts.get(id);
    if(list) for(const item of [...list]) remove(item,true,list);
    if(currentId.value===id) {generation++;error.value='';}
  }
  onUnmounted(()=>{for(const id of drafts.keys()) clear(id);drafts.clear();});
  return {items,blocked,error,add,remove,retry,clear};
}
