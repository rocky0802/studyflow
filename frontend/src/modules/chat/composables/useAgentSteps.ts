import { onUnmounted, shallowRef, watch, type Ref } from 'vue';
import { chatApi, type AgentStep } from '../api/chat.api';
import type { ChatMessage } from './useDemoChatConversations';

export function useAgentSteps(id:Ref<string>,messages:Ref<ChatMessage[]>,sending:Ref<boolean>,demo:boolean){
  const groups=shallowRef<Record<string,AgentStep[]>>({});
  const issue=shallowRef('');
  let revision=0, timer:number|undefined, disposed=false;
  async function refresh(){
    window.clearTimeout(timer);
    const key=id.value, ticket=++revision;
    if(!key || demo || disposed)return;
    try {
      const steps=await chatApi.steps(key);
      if(ticket!==revision)return;
      const byMessage:Record<string,AgentStep[]>={};
      for(const step of steps.reverse())(byMessage[step.messageId]??=[]).push(step);
      groups.value=byMessage;issue.value='';
    } catch {
      if(ticket===revision)issue.value='智能体步骤同步失败，请刷新后核实操作状态。';
    } finally {
      if(ticket===revision && sending.value)timer=window.setTimeout(refresh,2500);
    }
  }
  watch(id,()=>{groups.value={};issue.value='';void refresh();},{immediate:true,flush:'sync'});
  watch([sending,()=>messages.value.at(-1)?.agentSequence],()=>{
    window.clearTimeout(timer);timer=window.setTimeout(refresh,100);
  });
  onUnmounted(()=>{disposed=true;revision++;window.clearTimeout(timer);});
  return {agentSteps:groups,agentIssue:issue,refreshSteps:refresh};
}
