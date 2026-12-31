import { computed, reactive, watch, type Ref } from 'vue';
import { useProviderStore } from '@/modules/provider/stores/provider.store';
import { cleanParameters, supports } from '@/modules/provider/utils/routing';
import type { ImageParameters, ModelConfig } from '@/modules/provider/types/provider.types';
import type { Conversation } from './useChatConversations';
import type { DraftFile } from './useAttachments';

const imageOperations = ['generate','edit'] as const;
const optionKeys:Record<string,string> = {
  n:'IMAGE_COUNT', size:'IMAGE_SIZE', quality:'IMAGE_QUALITY', output_format:'IMAGE_FORMAT',
  background:'IMAGE_BACKGROUND', style:'IMAGE_STYLE', response_format:'IMAGE_RESPONSE_FORMAT'
};
type State = { image:boolean; chatId:string; imageId:string; params:ImageParameters };

export function useComposerModels(currentId:Ref<string>, current:Ref<Conversation | undefined>, items:Ref<DraftFile[]>) {
  const providers=useProviderStore();
  const chats=computed(()=>providers.available('chat'));
  const imageModels=computed(()=>providers.available(imageOperations));
  const states=new Map<string,State>();
  let lastImage='';
  const state=computed(()=>{
    const id=currentId.value;
    const saved=states.get(id);
    if(saved) return saved;
    const fresh=reactive<State>({image:false,chatId:current.value?.modelConfigId || '',imageId:'',params:{}});
    states.set(id,fresh);
    return fresh;
  });
  function promote(id:string) {
    const temp=states.get('');
    if(temp) {states.set(id,temp);states.delete('');}
  }
  const imageMode=computed(()=>state.value.image);
  const operation=computed(()=>imageMode.value ? imageOperations : 'chat' as const);
  const selectedModelId=computed(()=>imageMode.value ? state.value.imageId : state.value.chatId);
  const selectedModel=computed(()=>(imageMode.value ? imageModels.value : chats.value).find(m=>m.id===selectedModelId.value));
  const params=computed({get:()=>state.value.params,set:v=>{state.value.params=v;}});
  const allowed=computed(()=>{
    const route=selectedModel.value?.routing;
    return imageMode.value && route ? Object.keys(optionKeys).filter(key=>route.capabilities.includes(optionKeys[key]) || key in route.defaultParameters) : [];
  });
  const canMask=computed(()=>imageMode.value && selectedModel.value && supports(selectedModel.value,'edit') && selectedModel.value.routing?.capabilities.includes('IMAGE_MASK'));
  function sanitize(values:ImageParameters) {
    return Object.fromEntries(Object.entries(cleanParameters(values)).filter(([k,v])=>allowed.value.includes(k) && v!=='default'));
  }
  function pickImage(model?:ModelConfig) {
    if(state.value.imageId===model?.id) return;
    state.value.imageId=model?.id || '';
    params.value={...model?.routing?.defaultParameters};
  }
  watch([state,chats,imageModels],()=>{
    const s=state.value;
    if(chats.value.length && !s.chatId) s.chatId=chats.value.find(m=>m.isDefault)?.id || chats.value[0].id;
    if(!s.imageId) {
      pickImage(imageModels.value.find(m=>m.id===lastImage) || imageModels.value.find(m=>m.defaultImage) || imageModels.value.find(m=>supports(m,'generate')) || imageModels.value[0]);
    }
  },{immediate:true,flush:'sync'});
  function choose(id:string) {
    if(imageMode.value) {
      const model=imageModels.value.find(m=>m.id===id);
      if(model) {pickImage(model);lastImage=id;}
    } else if(chats.value.some(m=>m.id===id)) state.value.chatId=id;
  }
  function toggleCreation() {state.value.image=!imageMode.value;}
  function startImage(id?:string, edit=false) {
    state.value.image=true;
    const candidates=edit ? providers.available('edit') : imageModels.value;
    const match=candidates.find(m=>m.id===id) || candidates.find(m=>m.id===state.value.imageId) || candidates.find(m=>m.defaultImage) || candidates[0];
    if(match) choose(match.id);
    return match;
  }
  const modeNotice=computed(()=>{
    const mask=items.value.some(a=>a.mask);
    if(!imageMode.value && state.value.chatId && !selectedModel.value) return '当前聊天模型已不可用，请在右上角重新选择。';
    if(!imageMode.value) return mask ? '遮罩仅用于图片编辑，请移除遮罩或切回图片创作。' : '';
    const model=selectedModel.value;
    if(!model) return '没有可用的图片模型，请在模型服务中配置生成或编辑协议。';
    const refs=items.value.filter(a=>!a.mask);
    if(refs.some(a=>!a.mime.startsWith('image/'))) return '图片创作仅支持图片附件，请移除其他文件或切回普通对话使用。';
    if(refs.length && !supports(model,'edit')) return '当前模型不支持参考图，请在右上角选择支持图片编辑的模型。';
    if(refs.length>(model.routing?.maxReferences ?? 1)) return `该模型最多支持 ${model.routing?.maxReferences ?? 1} 张参考图。`;
    if(mask && (!canMask.value || !refs.length)) return '使用遮罩需要参考图和支持遮罩的编辑模型。';
    if(!refs.length && !supports(model,'generate')) return '当前模型仅支持编辑，请添加参考图或选择图片生成模型。';
    return '';
  });
  return {imageMode,operation,selectedModel,selectedModelId,textModel:computed(()=>state.value.chatId),params,allowed,canMask,sanitize,choose,toggleCreation,startImage,modeNotice,promote};
}
