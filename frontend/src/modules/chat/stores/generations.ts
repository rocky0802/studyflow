import { reactive } from 'vue';
import { defineStore,getActivePinia } from 'pinia';

// Only opaque job IDs live beyond a page mount. The authenticated server owns all text.
const useJobs=defineStore('chat-generation-index',()=>({jobs:reactive(new Map<string,string>())}));
const local=reactive(new Map<string,string>());
let owner='';
export function generationIndex(session:string){
  const jobs=getActivePinia()?useJobs().jobs:local;
  if(owner!==session){owner=session;jobs.clear();}
  return jobs;
}
