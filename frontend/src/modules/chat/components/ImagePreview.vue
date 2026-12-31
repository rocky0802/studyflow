<script setup lang="ts">
import { computed,ref } from 'vue';
const props=defineProps<{pictures:{src:string;name:string}[]}>();
const dialog=ref<HTMLDialogElement>(),src=ref(''),scale=ref(1),failed=ref(false);
const index=computed(()=>props.pictures.findIndex(p=>p.src===src.value));
const current=computed(()=>props.pictures[index.value]);
function show(url:string){src.value=url;scale.value=1;failed.value=false;dialog.value?.showModal();}
function move(step:number){const n=props.pictures.length;if(n)show(props.pictures[(index.value+step+n)%n].src);}
defineExpose({show});
</script>
<template>
  <dialog ref="dialog" v-dialog-overlay aria-label="图片预览" @keydown.left.prevent="move(-1)" @keydown.right.prevent="move(1)" @close="src=''">
    <header>
      <template v-if="pictures.length>1"><button type="button" @click="move(-1)">上一张</button>{{index+1}} / {{pictures.length}}<button type="button" @click="move(1)">下一张</button></template>
      <button type="button" :disabled="scale<=0.5" @click="scale-=0.25">缩小</button>{{scale*100}}%<button type="button" :disabled="scale>=4" @click="scale+=0.25">放大</button>
      <a v-if="current" :href="src" :download="current.name">下载</a><button type="button" @click="dialog?.close()">关闭</button>
    </header>
    <div v-if="current"><p v-if="failed">图片加载失败，请重新下载。</p><img v-else :src="src" :alt="current.name" :style="{zoom:scale}" @error="failed=true"/></div>
  </dialog>
</template>
<style scoped>
dialog{margin:auto;border:0;padding:12px;background:var(--surface);color:var(--text);border-radius:14px;max-width:96vw}dialog::backdrop{background:#101624bb}header{display:flex;align-items:center;justify-content:center;flex-wrap:wrap;gap:8px;font-size:var(--font-size-helper)}button,a{border:none;background:none;color:var(--text-brand);padding:6px;cursor:pointer}button:disabled{opacity:.45}div{max-height:76dvh;max-width:88vw;overflow:auto}img{display:block;margin:auto;max-width:86vw;max-height:74dvh;object-fit:contain}
</style>
