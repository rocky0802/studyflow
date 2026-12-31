import { ref,watch,onUnmounted } from 'vue';
import { knowledgeApi } from '../api/knowledge.api';
import type { KnowledgeBase, KnowledgeStatistics } from '../types/knowledge.types';

export function useKnowledge() {
  const bases=ref<KnowledgeBase[]>([]),statistics=ref<KnowledgeStatistics>();
  const page=ref(1),total=ref(0),keyword=ref(''),category=ref(''),sort=ref('updated');
  const error=ref(''),loading=ref(false);
  let generation=0,timer:number;
  async function refresh() {
    const stamp=++generation;loading.value=true;error.value='';
    try {
      const [data,stats]=await Promise.all([knowledgeApi.page({keyword:keyword.value,category:category.value,sort:sort.value,page:String(page.value)}),knowledgeApi.statistics()]);
      if(stamp!==generation) return;
      if(!data.items.length && page.value>1) { page.value--;return; }
      bases.value=data.items;total.value=data.total;statistics.value=stats;
    } catch(e) { if(stamp===generation) error.value=e instanceof Error?e.message:'加载失败'; }
    finally { if(stamp===generation) loading.value=false; }
  }
  watch([keyword,category,sort],()=>{window.clearTimeout(timer);timer=window.setTimeout(()=>{if(page.value===1) void refresh();else page.value=1;},220);});
  watch(page,refresh,{immediate:true});onUnmounted(()=>window.clearTimeout(timer));
  return {bases,statistics,error,loading,refresh,page,total,keyword,category,sort};
}
