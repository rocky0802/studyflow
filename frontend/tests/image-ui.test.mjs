import assert from 'node:assert/strict';
import { after, test } from 'node:test';
import { readFile } from 'node:fs/promises';
import { setTimeout as wait } from 'node:timers/promises';
import { build } from 'esbuild';
import { parse, compileScript } from '@vue/compiler-sfc';
import { JSDOM } from 'jsdom';

const liveOrigin=process.env.STUDYFLOW_TEST_PORT?`http://127.0.0.1:${Number(process.env.STUDYFLOW_TEST_PORT)}`:'';
const dom = new JSDOM('<!doctype html><body></body>', { url: liveOrigin || 'http://localhost' });
after(()=>dom.window.close());
for (const key of ['window','document','Document','Element','HTMLElement','HTMLSelectElement','HTMLInputElement','HTMLTextAreaElement','SVGElement','Node','localStorage','sessionStorage','history']) globalThis[key]=dom.window[key];
window.HTMLDialogElement.prototype.showModal=function(){ this.setAttribute('open',''); };
window.HTMLDialogElement.prototype.close=function(){ this.removeAttribute('open'); };
window.HTMLElement.prototype.scrollTo=()=>{};
window.matchMedia=()=>({ matches:false,addEventListener(){},removeEventListener(){} });
localStorage.setItem('token','fixture');
const bundle=await build({
  stdin:{ contents:`export {default as Chat} from './src/modules/chat/views/ChatPage.vue';
    export {default as Library} from './src/modules/knowledge/views/KnowledgeListView.vue';
    export {default as Importer} from './src/modules/knowledge/components/KnowledgeImport.vue';
    export {knowledgeApi} from './src/modules/knowledge/api/knowledge.api.ts';
    export {default as Bell} from './src/modules/notification/components/NotificationBell.vue';
    export {default as Inbox} from './src/modules/notification/views/NotificationView.vue';
    export {default as NotificationPreferences} from './src/modules/settings/components/NotificationPreferences.vue';
    export {useNotificationStore} from './src/modules/notification/stores/notification.store.ts';
    export {default as Composer} from './src/modules/chat/components/ChatComposer.vue';
    export {default as TaskForm} from './src/modules/tasks/components/TaskFormDrawer.vue';
    export {useNotes} from './src/modules/notes/composables/useNotes.ts';
    export {default as Selector} from './src/shared/components/ModelSelector.vue';
    export {default as Config} from './src/modules/provider/components/ModelConfigDialog.vue';
    export {default as Providers} from './src/modules/provider/views/ProviderView.vue';
    export {default as TestDialog} from './src/modules/provider/components/ImageTestDialog.vue';
    export {useProviderStore} from './src/modules/provider/stores/provider.store.ts';
    export {routeFor} from './src/modules/provider/utils/routing.ts';
    export {createApp,h,nextTick,ref} from 'vue'; export {createPinia} from 'pinia';
    export {createRouter,createMemoryHistory,RouterView} from 'vue-router';`,resolveDir:process.cwd() },
  bundle:true,write:false,platform:'node',format:'esm',mainFields:['module','main'],
  alias:{'@':`${process.cwd()}/src`,vue:`${process.cwd()}/node_modules/vue/dist/vue.runtime.esm-bundler.js`},
  define:{'import.meta.env':'{}',__VUE_OPTIONS_API__:'true',__VUE_PROD_DEVTOOLS__:'false',__VUE_PROD_HYDRATION_MISMATCH_DETAILS__:'false'},
  plugins:[{name:'vue',setup(builder){
    builder.onLoad({filter:/\.vue$/},async ({path})=>{
      const {descriptor}=parse(await readFile(path,'utf8'),{filename:path});
      return {contents:compileScript(descriptor,{id:path,inlineTemplate:true}).content,loader:'ts'};
    });
    builder.onLoad({filter:/\.css$/},()=>({contents:'',loader:'js'}));
    builder.onLoad({filter:/\.svg$/},()=>({contents:'export default "fixture.svg"',loader:'js'}));
  }}]
});
const ui=await import(`data:text/javascript;base64,${Buffer.from(bundle.outputFiles[0].text).toString('base64')}`);
const model={id:'i',modelId:'image-model',displayName:'Image',providerId:'p',enabled:true,types:['image'],routing:ui.routeFor('image'),capabilities:[]};
model.routing.capabilities.push('IMAGE_COUNT');
const text={...model,id:'t',modelId:'chat-model',types:['chat'],displayName:'Chat',routing:ui.routeFor('chat')};
const change=(input,value,event='change')=>{ input.value=value;input.dispatchEvent(new window.Event(event,{bubbles:true})); };
async function waitForState(check){
  for(let i=0;i<100;i++){if(check())return;await wait(25);}
  assert.fail('Expected component state was not reached');
}
async function mount(t,component,props={},models=[model,text]) {
  const host=document.createElement('div');document.body.append(host);
  const app=ui.createApp({render:()=>ui.h(component,props)});
  const router=ui.createRouter({history:ui.createMemoryHistory(),routes:[{path:'/:pathMatch(.*)*',component}]});
  await router.push('/chat');app.use(router);app.use(ui.createPinia());
  const store=ui.useProviderStore();store.models=models;store.selectedProviderId='p';
  store.providers=[{id:'p',name:'Gateway',enabled:true,protocol:'openai-chat-completions',baseUrl:'https://models.test/v1'}];
  app.mount(host);t.after(()=>{app.unmount();host.remove();});await wait(10);return host;
}
test('notification settings can initialize independently, retry empty responses and show channels',async t=>{
  let reads=0;
  t.mock.method(globalThis,'fetch',async (url,options)=>{
    assert.equal(options.headers.Authorization,`Bearer ${localStorage.getItem('token')}`);
    if(url.endsWith('/notification-preferences')) {
      if(++reads===1) return new Response(null,{status:204});
      return Response.json({data:{inApp:true,quiet:false,start:'22:00',end:'08:00',timezone:'Asia/Shanghai',events:{},labels:{}}});
    }
    if(url.endsWith('/notification-channels/status')) return Response.json({data:{bots:[],accounts:[]}});
    if(url.endsWith('/stream')) return new Response(null,{status:503});
    return Response.json({data:url.endsWith('/summary')?{totalCount:0,readCount:0,unreadCount:0}:{items:[],total:0}});
  });
  const host=await mount(t,ui.NotificationPreferences);
  const store=ui.useNotificationStore();
  t.after(()=>store.resetNotificationState());
  assert.equal(reads,1);
  assert.doesNotMatch(host.textContent,/正在读取通知设置/);
  host.querySelector('[role=alert] button').click();
  await wait(20);
  assert.equal(reads,2);
  assert.equal(host.querySelector('[aria-label="站内通知"]').getAttribute('aria-checked'),'true');
  assert.ok(host.querySelector('[aria-label="选择发件账户"]'));
});
test('reopening notification settings refreshes cached preferences and recovers from an inbox reset',async t=>{
  let reads=0,channels=0;
  t.mock.method(globalThis,'fetch',async url=>{
    if(url.endsWith('/notification-preferences')) {
      reads++;
      return Response.json({data:{inApp:reads===1,quiet:false,start:'22:00',end:'08:00',timezone:'Asia/Shanghai',events:{},labels:{}}});
    }
    if(url.endsWith('/notification-channels/status')) {
      channels++;
      return Response.json({data:{bots:[],accounts:[]}});
    }
    if(url.endsWith('/stream')) return new Response(null,{status:503});
    return Response.json({data:url.endsWith('/summary')?{totalCount:0,readCount:0,unreadCount:0}:{items:[],total:0}});
  });
  const show=ui.ref(false);
  const host=await mount(t,{setup:()=>()=>show.value?ui.h(ui.NotificationPreferences):null});
  const store=ui.useNotificationStore();
  t.after(()=>store.resetNotificationState());
  await store.initialize(localStorage.getItem('token'));
  await ui.nextTick();
  assert.equal(store.preferences.inApp,true);
  show.value=true;
  await wait(20);
  assert.equal(reads,2);
  assert.equal(channels,1);
  const toggle=()=>host.querySelector('[aria-label="站内通知"]')?.getAttribute('aria-checked');
  assert.equal(toggle(),'false');
  store.resetNotificationState();
  await wait(20);
  assert.equal(toggle(),'false');
  assert.ok(host.querySelector('[aria-label="选择发件账户"]'));
  assert.equal(host.querySelector('[role=alert]'),null);
  const token=localStorage.getItem('token');
  try {
    localStorage.removeItem('token');
    await store.initialize('');
    await ui.nextTick();
    assert.equal(toggle(),undefined);
    assert.match(host.textContent,/重新登录/);
  } finally { localStorage.setItem('token',token); }
});
test('notification preferences use their own authorization when the stream is rejected',async t=>{
  let authorized=true;
  t.mock.method(globalThis,'fetch',async url=>{
    if(url.endsWith('/stream')) return new Response(null,{status:401});
    if(url.endsWith('/notification-preferences')) {
      if(!authorized) return Response.json({message:'expired'},{status:401});
      return Response.json({data:{inApp:true,events:{},labels:{},timezone:'Asia/Shanghai'}});
    }
    if(url.endsWith('/notification-channels/status')) return Response.json({data:{bots:[],accounts:[]}});
    return Response.json({data:url.endsWith('/summary')?{totalCount:0,readCount:0,unreadCount:0}:{items:[],total:0}});
  });
  const host=await mount(t,ui.NotificationPreferences);
  const store=ui.useNotificationStore();
  t.after(()=>store.resetNotificationState());
  await store.initialize(localStorage.getItem('token'));
  await wait(20);
  assert.equal(store.connection,'closed');
  assert.ok(host.querySelector('[aria-label="站内通知"]'));
  authorized=false;
  await store.openPreferences();
  await ui.nextTick();
  assert.equal(store.preferences,null);
  assert.equal(store.channels,null);
  assert.match(host.textContent,/重新登录/);
});
test('optimizer replaces, undoes, preserves composer context and releases both send paths',async t=>{
  let mode='ok',resolveStale;
  const timer=window.setTimeout.bind(window);
  t.mock.method(window,'setTimeout',(fn,ms,...args)=>timer(fn,ms===35000?15:ms,...args));
  const result=()=>Response.json({success:true,data:{optimizedPrompt:'优化后'}});
  t.mock.method(globalThis,'fetch',async (url,opts)=>{
    if(mode==='timeout')return new Promise((_,reject)=>opts.signal.addEventListener('abort',()=>reject(opts.signal.reason)));
    if(mode==='failed')throw new Error('offline');
    if(mode==='stale')return new Promise(resolve=>{resolveStale=()=>resolve(result());});
    return result();
  });
  const draft=ui.ref('原文'),sent=[];
  const host=await mount(t,{setup:()=>()=>ui.h(ui.Composer,{
    modelValue:draft.value,'onUpdate:modelValue':v=>draft.value=v,sending:false,accept:'',audio:false,textModel:'t',
    web:true,levels:['high'],effort:'high',onSend:()=>sent.push(draft.value)
  },{agent:()=>ui.h('select',{class:'mode'},[ui.h('option','智能体')]),default:()=>ui.h('span',{class:'file'},'note.txt')})});
  const input=host.querySelector('textarea'),button=host.querySelector('.send-button-modern');
  const optimize=host.querySelector('[title="优化提示词"]');
  const attachment=host.querySelector('.file'),agent=host.querySelector('.mode');
  optimize.click();await wait(5);
  assert.equal(input.value,'优化后');assert.equal(host.querySelector('dialog'),null);assert.equal(button.disabled,false);
  assert.equal(host.querySelector('.file'),attachment);assert.equal(host.querySelector('.mode'),agent);
  assert.match(host.textContent,/联网时/);assert.equal(ui.useProviderStore().models[1].id,'t');
  host.querySelector('.optimization-actions button').click();await ui.nextTick();assert.equal(input.value,'原文');
  optimize.click();await wait(5);button.click();assert.deepEqual(sent,['优化后']);
  change(input,'继续编辑','input');await ui.nextTick();
  input.dispatchEvent(new window.KeyboardEvent('keydown',{key:'Enter',ctrlKey:true,bubbles:true,cancelable:true}));
  assert.deepEqual(sent,['优化后','继续编辑']);
  for(mode of ['failed','timeout']){
    optimize.click();await wait(35);assert.equal(input.value,'继续编辑');assert.equal(button.disabled,false);assert.equal(optimize.disabled,false);
  }
  assert.match(host.textContent,/优化超时/);
  mode='stale';optimize.click();await ui.nextTick();assert.ok(button.disabled);
  change(input,'更新的输入','input');await ui.nextTick();resolveStale();await wait(5);
  assert.equal(input.value,'更新的输入');assert.equal(button.disabled,false);
});
test('provider view survives warm Pinia, route history, direct entry, retry and empty results',async t=>{
  let mode='ok';
  const provider={id:'p',name:'Gateway',enabled:true,endpointType:'openai-chat-completions',providerType:'custom',baseUrl:'https://models.test/v1',requestSettings:{testTimeoutMs:5000}};
  t.mock.method(globalThis,'fetch',async url=>{
    if(mode==='failed')throw new Error('offline');
    return Response.json({success:true,data:mode==='ok'&&String(url).endsWith('/providers')?[provider]:[]});
  });
  const routes=['/chat','/dashboard','/settings','/providers'].map(path=>({path,component:path==='/providers'?ui.Providers:{render:()=>ui.h('div',path)}}));
  async function boot(path){
    const host=document.createElement('div');document.body.append(host);
    const router=ui.createRouter({history:ui.createMemoryHistory(),routes});
    const app=ui.createApp({render:()=>ui.h(ui.RouterView)});
    await router.push(path);app.use(router);app.use(ui.createPinia());
    if(path!=='/providers')await ui.useProviderStore().initialize();
    app.mount(host);t.after(()=>{app.unmount();host.remove();});await wait(10);
    return {router,host};
  }
  const visible=host=>assert.equal(host.querySelector('h1')?.textContent,'Gateway',host.textContent.slice(0,150));
  const {router,host}=await boot('/chat');
  for(const path of ['/chat','/dashboard','/settings','/chat']){
    await router.push(path);await router.push('/providers');await ui.nextTick();visible(host);
  }
  router.back();await wait(10);assert.match(host.textContent,/chat/);router.forward();await wait(10);visible(host);
  await Promise.all([router.push('/chat'),router.push('/settings'),router.push('/providers')]);await wait(10);visible(host);
  visible((await boot('/providers')).host);visible((await boot('/providers')).host);
  mode='failed';const failed=(await boot('/providers')).host;
  assert.ok(failed.querySelector('.provider-notice[role=alert]'));mode='ok';failed.querySelector('.provider-notice[role=alert] button').click();await wait(10);visible(failed);
  mode='empty';const empty=(await boot('/providers')).host;
  assert.ok(empty.querySelector('.add-provider-button'));assert.equal(empty.querySelector('[role=alert]'),null);
});
if(liveOrigin) test('live composer posts real files to Spring and restores the message',async t=>{
  const nativeFetch=globalThis.fetch;
  const lifetime=new AbortController();
  t.after(()=>lifetime.abort());
  t.mock.method(globalThis,'fetch',(url,opts)=>nativeFetch(new URL(url,liveOrigin),{
    ...opts,signal:opts?.signal?AbortSignal.any([opts.signal,lifetime.signal]):lifetime.signal
  }));
  globalThis.XMLHttpRequest=window.XMLHttpRequest;
  localStorage.setItem('token',process.env.STUDYFLOW_TEST_TOKEN);
  const host=await mount(t,ui.Chat);
  const store=ui.useProviderStore();store.models=[{...text,id:process.env.STUDYFLOW_TEST_MODEL}];
  const until=async check=>{
    for(let i=0;i<240;i++){if(check())return;await wait(50);}
    assert.fail('UI did not settle: '+host.querySelector('[role=alert],.chat-files')?.textContent);
  };
  await until(()=>host.querySelector('.conversation-item.active'));
  const input=host.querySelector('textarea');
  const paste=file=>{
    const e=new window.Event('paste',{bubbles:true,cancelable:true});
    Object.defineProperty(e,'clipboardData',{value:{files:[file]}});input.dispatchEvent(e);assert.ok(e.defaultPrevented);
  };
  const screenshot=new File([Buffer.from(process.env.STUDYFLOW_TEST_PNG,'base64')],'paste.png',{type:'image/png'});
  // JSDOM XHR expects its own Blob implementation, Node provides the browser File methods.
  const send=window.XMLHttpRequest.prototype.send;
  t.mock.method(window.XMLHttpRequest.prototype,'send',function(file){
    void file.arrayBuffer().then(data=>send.call(this,new window.Blob([data],{type:'application/octet-stream'})));
  });
  paste(screenshot);paste(screenshot);
  await until(()=>host.querySelector('.chat-file img') && host.querySelector('.chat-files').textContent.includes('已就绪'));
  assert.equal(host.querySelectorAll('.chat-file').length,1);
  host.querySelector('[aria-label="移除 paste.png"]').click();
  paste(new File(['{bad json'],'bad.json',{type:'application/json'}));
  await until(()=>host.querySelector('.chat-file.failed'));
  assert.ok(host.querySelector('.send-button-modern').disabled);
  const retry=[...host.querySelectorAll('.chat-file button')].find(el=>el.textContent==='重试');
  retry.click();await ui.nextTick();assert.ok(!host.querySelector('.chat-file.failed'));
  await until(()=>host.querySelector('.chat-file.failed'));
  host.querySelector('[aria-label="移除 bad.json"]').click();
  paste(new File(['live document text'],'学习资料.txt',{type:'text/plain'}));
  paste(new File(['class StudyFlow {}'],'StudyFlow.java',{type:'text/plain'}));
  await until(()=>[...host.querySelectorAll('.chat-file')].filter(el=>el.textContent.includes('已就绪')).length===2);
  change(input,'summarize document','input');await ui.nextTick();host.querySelector('.send-button-modern').click();
  const names=root=>[...root.querySelectorAll('.user .attachments .card strong')].map(el=>el.textContent);
  await until(()=>names(host).length===2);
  assert.deepEqual(names(host),['学习资料.txt','StudyFlow.java']);
  assert.equal(host.querySelector('.user-message-bubble').textContent,'summarize document');
  const headers={Authorization:`Bearer ${localStorage.getItem('token')}`};
  const conversations=await (await fetch('/api/chat/conversations',{headers})).json();
  const messages=await fetch(`/api/chat/conversations/${conversations.data.items[0].id}/messages`,{headers});
  const question=(await messages.json()).data.items[0];
  assert.equal(question.content,'summarize document');
  assert.deepEqual(question.attachments.map(a=>a.name),names(host));
  const id=question.attachments[0].id;
  const download=await fetch(`/api/chat/attachments/${id}/file`,{headers});
  assert.equal(await download.text(),'live document text');
  const library=await mount(t,ui.Library);
  await until(()=>library.querySelector('.knowledge-stats'));
  library.querySelector('.knowledge-primary').click();await ui.nextTick();
  const form=document.querySelector('.knowledge-dialog');
  change(form.querySelector('input'),'实验记录','input');await ui.nextTick();
  form.dispatchEvent(new window.Event('submit',{bubbles:true,cancelable:true}));
  await until(()=>library.querySelector('.knowledge-base-card'));
  const [base]=await ui.knowledgeApi.list();assert.equal(base.name,'实验记录');
  const center=await mount(t,{render:()=>ui.h('div',{},[ui.h(ui.Bell),ui.h(ui.Inbox)])});
  const inbox=ui.useNotificationStore();t.after(()=>inbox.resetNotificationState());
  await inbox.initialize(localStorage.getItem('token'));
  await until(()=>inbox.connection==='online'&&inbox.preferences);
  assert.equal(inbox.totalCount,0);assert.doesNotMatch(center.textContent,/演示模式/);
  const panel=await mount(t,ui.Importer,{base});
  await until(()=>!panel.querySelector('button').disabled);
  const files=[new File(['# 数值\n样品 Z-902 预热 37 秒。'],'样品.md'),new File(['操作手册'],'手册.txt')];
  const ev=new window.Event('drop',{bubbles:true,cancelable:true});Object.defineProperty(ev,'dataTransfer',{value:{files}});
  panel.querySelector('.kb-import').dispatchEvent(ev);
  await until(()=>panel.textContent.includes('2 份资料已提交'));
  // parsed becomes true at CHUNKING, before chunks and the batch notice are committed.
  let rows;
  for(let i=0;i<80;i++){
    rows=await ui.knowledgeApi.documents(base.id,{});
    if(rows.items.length===2 && rows.items.every(d=>['FAILED','PARSED','READY'].includes(d.status))) break;
    await wait(100);
  }
  assert.equal(rows.total,2);assert.equal(rows.items.length,2);
  assert.ok(rows.items.every(d=>d.parsed && d.status==='PARSED' && d.chunkCount>0),JSON.stringify(rows.items.map(d=>[d.status,d.chunkCount])));
  assert.equal((await ui.knowledgeApi.statistics()).parsedDocuments,2);
  const note=rows.items.find(d=>d.fileType==='md');assert.match((await ui.knowledgeApi.chunks(note.id,1)).items[0].content,/Z-902/);
  assert.equal((await ui.knowledgeApi.events()).filter(x=>x.title.includes('本批资料')).length,1);
  await until(()=>center.querySelector('.nf-bell-badge')?.textContent==='1'&&center.querySelector('.nf-item-title')?.textContent.includes('本批资料'));
  assert.equal(inbox.unreadCount,1);assert.equal(inbox.recentNotifications[0].id,inbox.notifications[0].id);
  await inbox.markAllAsRead();assert.equal(inbox.unreadCount,0);
  await inbox.savePreferences({quiet:true});inbox.resetNotificationState();await inbox.initialize(localStorage.getItem('token'));
  await until(()=>inbox.preferences?.quiet);assert.equal(inbox.readCount,1);inbox.resetNotificationState();
  const clip=new window.Event('paste',{bubbles:true,cancelable:true});
  Object.defineProperty(clip,'clipboardData',{value:{files:[screenshot,new File(['clipboard reference'],'clipboard.txt')]}});
  document.dispatchEvent(clip);assert.ok(clip.defaultPrevented);
  for(let i=0;i<120;i++){
    const docs=await ui.knowledgeApi.documents(base.id,{});
    if(docs.items.some(d=>d.status==='FAILED')&&docs.items.filter(d=>d.status==='PARSED').length===3) break;
    await wait(100);
  }
  const pasted=await ui.knowledgeApi.documents(base.id,{});
  assert.equal(pasted.items.find(d=>d.name==='clipboard.txt')?.status,'PARSED');
  assert.match(pasted.items.find(d=>d.fileType==='png')?.errorMessage||'',/视觉/);
  await ui.knowledgeApi.remove(base.id);assert.equal((await ui.knowledgeApi.statistics()).totalDocuments,0);
  const restored=await mount(t,ui.Chat,{},store.models);
  await until(()=>names(restored).length===2);
  assert.deepEqual(names(restored),['学习资料.txt','StudyFlow.java']);
  assert.equal(restored.querySelector('.user-message-bubble').textContent,'summarize document');
});
test('one-off editor requests a single server preview and discards cron and end fields',async t=>{
  const previews=[];let saved;
  t.mock.method(globalThis,'fetch',async(url,options)=>{
    if(url==='/api/settings/learning')return Response.json({success:true,data:{timezone:'Asia/Shanghai',reviewTime:'19:00'}});
    assert.equal(url,'/api/tasks/schedule/preview');previews.push(JSON.parse(options.body));
    return Response.json({success:true,data:['2027-01-01T00:00:00Z']});
  });
  await mount(t,ui.TaskForm,{onSave:v=>saved=JSON.parse(JSON.stringify(v))});
  const drawer=document.querySelector('.task-drawer');
  const select=[...drawer.querySelectorAll('select')].find(s=>s.querySelector('option[value=once]'));
  change(select,'cron');await ui.nextTick();change(drawer.querySelector('.task-cron-editor input'),'0 0 8 * * ?','input');
  change(select,'once');await wait(370);
  assert.ok(drawer.querySelector('[type=date]').value);assert.ok(drawer.querySelector('[type=time]').value);
  assert.doesNotMatch(drawer.textContent,/结束日期|最大执行次数|开始日期/);
  assert.equal(previews.length,1);assert.equal(previews[0].timezone,'Asia/Shanghai');
  assert.equal(drawer.querySelectorAll('.task-preview span').length,1);
  assert.match(drawer.querySelector('.task-preview').textContent,/08:00/);
  change(drawer.querySelector('[maxlength="80"]'),'task','input');drawer.querySelector('.task-button-primary').click();
  assert.equal(saved.maxRuns,1);assert.equal(saved.endAt,undefined);assert.equal(saved.cronExpression,undefined);
});
test('new task waits for account zone, retries settings and preserves edits',async t=>{
  let reads=0,preview;
  t.mock.method(globalThis,'fetch',async(url,options)=>{
    if(url==='/api/settings/learning')return ++reads===1?Response.json({}, {status:503}):Response.json({data:{timezone:'Pacific/Honolulu',reviewTime:'19:00'}});
    assert.equal(url,'/api/tasks/schedule/preview');preview=JSON.parse(options.body);
    return Response.json({data:['2026-12-31T22:01:00Z']});
  });
  await mount(t,ui.TaskForm,{});
  const drawer=document.querySelector('.task-drawer');
  await waitForState(()=>drawer.textContent.includes('点击重试'));
  assert.ok(drawer.querySelector('.task-button-primary').disabled);
  change(drawer.querySelector('[type=time]'),'12:01','input');
  drawer.querySelector('.task-drawer-foot button').click();
  await waitForState(()=>drawer.querySelector('.task-preview').textContent.includes('2026-12-31 12:01'));
  assert.equal(preview.timezone,'Pacific/Honolulu');assert.equal(preview.runTime,'12:01');
  assert.equal(reads,2);assert.ok(!drawer.querySelector('.task-button-primary').disabled);
});
test('knowledge import rejects incomplete attachment limits without rendering errors',async t=>{
  t.mock.method(globalThis,'fetch',async()=>Response.json({data:[]}));
  const panel=await mount(t,ui.Importer,{base:{id:'fixture'}});
  await waitForState(()=>panel.textContent.includes('附件限制数据不完整'));
  assert.ok(panel.querySelector('.knowledge-primary').disabled);
});
test('note autosave debounces, serializes revisions and protects unsaved content on failure',async t=>{
  const writes=[];
  let notes,release,fail=false;
  const repo={list:async()=>({items:[],total:0}),async update(id,patch,version){
    writes.push([patch.content,version]);
    if(writes.length===1) await new Promise(resolve=>{release=resolve;});
    if(fail)throw new Error('offline');
    return {id,...patch,version:version+1};
  }};
  await mount(t,{setup(){notes=ui.useNotes(()=>repo);return ()=>null;}});
  notes.install({id:'note',title:'Title',content:'first',version:1});
  notes.content.value='draft';await wait(150);notes.content.value='second';
  await wait(500);assert.equal(writes.length,0);
  await waitForState(()=>writes.length===1);
  notes.content.value='third';await ui.nextTick();release();
  await waitForState(()=>!notes.dirty.value);
  assert.deepEqual(writes,[['second',1],['third',2]]);
  fail=true;notes.content.value='fourth';await ui.nextTick();assert.equal(await notes.flush(),false);
  const leave=new window.Event('beforeunload',{cancelable:true});window.dispatchEvent(leave);
  assert.ok(leave.defaultPrevented);assert.ok(notes.dirty.value);assert.equal(notes.content.value,'fourth');
  fail=false;assert.ok(await notes.flush());assert.equal(notes.note.value.version,4);assert.ok(!notes.dirty.value);
});
test('optimization does not submit, preserves typing and toggles, supports undo and image prompts',async t=>{
  const writes=[];let resolve;
  t.mock.method(globalThis,'fetch',async(url,opts)=>{
    if(url.includes('/conversations?'))return Response.json({success:true,data:{items:[],total:0}});
    if(url.endsWith('/tools'))return Response.json({success:true,data:{enabled:true,searchProvider:'tavily',hasKey:true,baseUrl:'https://search.example.org'}});
    if(url.endsWith('/optimize')){writes.push(JSON.parse(opts.body));return new Promise(r=>resolve=r);}
    if(opts?.method==='POST')writes.push(url);
    return Response.json({success:true,data:{}});
  });
  const chat={...text,routing:{...text.routing,reasoningEfforts:['low','high']}};
  const host=await mount(t,ui.Chat,{},[model,chat]);const input=host.querySelector('textarea');
  const wand=host.querySelector('[title="优化提示词"]'),web=host.querySelector('[title="联网搜索"]');
  assert.ok(wand.disabled);web.click();change(input,'original','input');await ui.nextTick();
  assert.equal(host.querySelectorAll('[aria-label="思考强度"] option').length,3);
  wand.click();await ui.nextTick();assert.ok(wand.disabled);change(input,'manual','input');await ui.nextTick();
  resolve(Response.json({success:true,data:{originalPrompt:'original',optimizedPrompt:'optimized',modelName:'test',durationMs:10}}));await wait(15);assert.equal(input.value,'manual');
  assert.equal(host.querySelector('.optimization-actions button'),null);
  wand.click();await ui.nextTick();assert.equal(writes[1].mode,'TEXT');
  resolve(Response.json({success:true,data:{originalPrompt:'manual',optimizedPrompt:'optimized',modelName:'test',durationMs:10}}));await wait(15);
  assert.equal(input.value,'optimized');assert.equal(host.querySelector('.optimization-actions button').textContent,'撤销优化');
  host.querySelector('.optimization-actions button').click();await ui.nextTick();assert.equal(input.value,'manual');
  assert.equal(web.getAttribute('aria-pressed'),'true');
  host.querySelector('[title="图片创作"]').click();await ui.nextTick();assert.equal(host.querySelector('[aria-label="思考强度"]'),null);
  wand.click();await ui.nextTick();assert.equal(writes[2].mode,'IMAGE');assert.equal(writes[2].modelId,chat.id);
  resolve(Response.json({success:true,data:{originalPrompt:'manual',optimizedPrompt:'visual',modelName:'test',durationMs:10}}));await wait(15);
  assert.equal(input.value,'visual');assert.equal(host.querySelector('.prompt-preview'),null);
  wand.click();await ui.nextTick();resolve(Response.json({success:false,message:'failed'},{status:502}));await wait(15);
  assert.equal(input.value,'visual');assert.equal(writes.length,4);assert.match(host.textContent,/failed/);
});
test('unmount detaches without stop; reopening replaces snapshots and never resubmits',async t=>{
  const writes=[];let job,closed=false,snapshots=0;
  const ok=data=>Response.json({success:true,data});
  t.mock.method(globalThis,'fetch',async(url,opts)=>{
    if(opts?.method==='POST')writes.push(url);
    if(url.includes('/conversations?'))return ok({items:[{id:'background',title:'background',activeJobId:job,updatedAt:new Date().toISOString()}],total:1});
    if(url.endsWith('/stream')){
      job='job';
      return new Response(new ReadableStream({start(controller){
        controller.enqueue(new TextEncoder().encode('event: start\ndata: {"taskId":"job","messageId":"answer","userMessageId":"question"}\n\nevent: delta\ndata: {"content":"partial"}\n\n'));
        opts.signal.addEventListener('abort',()=>{closed=true;controller.close();});
      }}),{headers:{'Content-Type':'text/event-stream'}});
    }
    if(url.includes('/generation?')){
      snapshots++;
      if(snapshots>1)job=null;
      return ok({taskId:'job',messageId:'answer',phase:job?'generating':'ended',content:'partial updated'});
    }
    if(url.includes('/messages?')){
      const items=job===undefined?[]:[{id:'question',role:'user',content:'hello'},{id:'answer',role:'assistant',status:job?'generating':'completed',content:job?'partial':'full response'}];
      return ok({items,total:items.length});
    }
    return ok({});
  });
  let cleanup;
  const first=await mount({after:fn=>cleanup=fn},ui.Chat);
  change(first.querySelector('textarea'),'hello','input');await ui.nextTick();first.querySelector('.send-button-modern').click();await wait(40);
  assert.match(first.textContent,/partial/);cleanup();assert.ok(closed);
  const second=await mount(t,ui.Chat);
  for(let i=0;i<50&&!snapshots;i++)await wait(50);
  assert.match(second.textContent,/partial updated/);assert.doesNotMatch(second.textContent,/partialpartial/);
  for(let i=0;i<50&&!second.textContent.includes('full response');i++)await wait(50);
  assert.match(second.textContent,/full response/);assert.deepEqual(writes,['/api/chat/stream']);
});
test('model editor uses the close icon and dismisses without submitting',async t=>{
  let closed=false;
  const host=await mount(t,ui.Config,{model,onClose:()=>{closed=true;},onSubmit:()=>assert.fail('unexpected save')});
  const close=host.querySelector('.dialog-close');
  assert.ok(close.querySelector('svg path'));
  close.click();assert.ok(closed);
});
test('default selector for other assistants remains chat only',async t=>{
  const host=await mount(t,ui.Selector);
  host.querySelector('.model-selector').click();await ui.nextTick();
  assert.deepEqual([...host.querySelectorAll('.model-option strong')].map(el=>el.textContent),['Chat']);
});
test('composer preserves plain paste and collects clipboard files and dropped files',async t=>{
  const added=[];
  const host=await mount(t,ui.Composer,{modelValue:'',sending:false,accept:'.png,.docx,.xlsx,.pptx',audio:false,onAdd:files=>added.push(files)});
  const input=host.querySelector('textarea');
  function transfer(name,data) {
    const event=new window.Event(name,{bubbles:true,cancelable:true});
    Object.defineProperty(event,name==='paste'?'clipboardData':'dataTransfer',{value:data});
    input.dispatchEvent(event);return event.defaultPrevented;
  }
  assert.equal(transfer('paste',{files:[],items:[{kind:'string'}]}),false);
  assert.equal(transfer('paste',{files:[],items:[{kind:'file',getAsFile:()=>null}]}),false);
  const screenshot=new File([Buffer.from('89504e470d0a1a0a','hex')],'screenshot.png',{type:'image/png'});
  const office=['docx','pptx','xlsx'].map(ext=>new File(['PK'],'report.'+ext));
  assert.ok(transfer('paste',{files:[],items:[{kind:'file',getAsFile:()=>screenshot}]}));
  assert.ok(transfer('paste',{files:office}));assert.ok(transfer('drop',{files:office,types:['Files']}));
  assert.deepEqual(added,[[screenshot],office,office]);
  assert.ok(host.querySelector('input[type=file][hidden][multiple]'));
});
test('chat header switches between generation, editing and text without submitting the draft',async t=>{
  const writes=[];
  const reply=data=>Response.json({success:true,data});
  t.mock.method(globalThis,'fetch',async(url,options)=>{
    if(options?.method && options.method!=='GET') writes.push([options.method,url,options.body]);
    if(url.includes('/conversations?'))return reply({items:[{id:'c',title:'History',updatedAt:new Date().toISOString()}],total:1});
    if(url.includes('/messages?'))return reply({items:[{id:'q',role:'user',content:'hello'}],total:1});
    if(options?.method==='PATCH')return reply({id:'c',modelConfigId:'t'});
    return reply({});
  });
  const host=await mount(t,ui.Chat);
  const store=ui.useProviderStore();
  const edit={...model,id:'e',displayName:'Editor',routing:{...model.routing,supportedProtocols:['OPENAI_IMAGE_EDITS'],capabilities:['TEXT_INPUT','IMAGE_INPUT','IMAGE_OUTPUT','IMAGE_EDIT']}};
  store.models.push(edit,{...model,id:'off',enabled:false},{...model,id:'both',displayName:'Both',routing:{...model.routing,supportedProtocols:[...model.routing.supportedProtocols,...edit.routing.supportedProtocols],capabilities:[...model.routing.capabilities,...edit.routing.capabilities]}});
  const selector=()=>host.querySelector('.model-selector');
  const creation=host.querySelector('[title="图片创作"]');
  assert.ok(!host.querySelector('.mode-select'));
  const draft=host.querySelector('.chat-composer-modern textarea');
  change(draft,'keep this draft','input');
  async function select(name,label) {
    selector().click();await ui.nextTick();
    const options=[...host.querySelectorAll('.model-option')];
    assert.deepEqual(options.map(el=>el.querySelector('strong').textContent),label?['Image','Editor','Both']:['Chat']);
    const option=options.find(el=>el.querySelector('strong').textContent===name);
    if(label) assert.ok(option.textContent.includes(label));
    option.click();await ui.nextTick();
    assert.equal(selector().textContent.trim(),name);
  }
  assert.equal(selector().textContent.trim(),'Chat');
  creation.click();await ui.nextTick();assert.equal(selector().textContent.trim(),'Image');
  await select('Image','生成图片');
  assert.equal(creation.getAttribute('aria-pressed'),'true');assert.ok(!host.querySelector('.chat-composer-modern .image-params'));
  host.querySelector('[aria-label="图片设置"][type=button]').click();await ui.nextTick();
  assert.equal(host.querySelectorAll('dialog[open] .image-params select').length,1);
  host.querySelector('dialog[open]').close();
  assert.ok(!host.querySelector('.image-references'));
  await select('Editor','编辑图片');
  assert.equal(host.querySelector('[aria-label="图片设置"]'),null);
  assert.equal(creation.getAttribute('aria-pressed'),'true');assert.ok(!host.querySelector('.image-references'));
  await select('Both','生成图片');assert.equal(creation.getAttribute('aria-pressed'),'true');
  assert.deepEqual(writes,[]);
  creation.click();await ui.nextTick();assert.equal(selector().textContent.trim(),'Chat');
  creation.click();await ui.nextTick();assert.equal(selector().textContent.trim(),'Both');
  creation.click();await ui.nextTick();
  await select('Chat');
  assert.equal(creation.getAttribute('aria-pressed'),'false');assert.ok(!host.querySelector('.image-tools'));
  assert.equal(host.querySelector('.chat-composer-modern textarea').value,'keep this draft');
  assert.deepEqual(writes,[['PATCH','/api/chat/conversations/c',JSON.stringify({modelConfigId:'t'})]]);
});
test('configuration selects image routes, hides sampling controls and does not default to streaming',async t=>{
  let result;
  const host=await mount(t,ui.Config,{onSubmit:value=>{result=value;}});
  change(host.querySelector('select'),'image');await ui.nextTick();
  assert.match(host.textContent,/https:\/\/models.test\/v1\/images\/generations/);
  assert.doesNotMatch(host.textContent,/Temperature/);
  const inputs=host.querySelectorAll('.form-grid input');
  change(inputs[0],'image-model','input');change(inputs[1],'Image','input');
  const edit=[...host.querySelectorAll('label')].find(l=>l.textContent.includes('images/edits'));
  edit.querySelector('input').click();await ui.nextTick();
  host.querySelector('form').dispatchEvent(new window.Event('submit',{cancelable:true}));
  assert.deepEqual(result.routing.supportedProtocols,['OPENAI_IMAGE_GENERATIONS','OPENAI_IMAGE_EDITS']);
  assert.ok(result.routing.capabilities.includes('IMAGE_EDIT'));assert.ok(!result.routing.capabilities.includes('STREAMING'));
});
test('image test needs an explicit confirmation and does not submit on open',async t=>{
  let calls=0;
  t.mock.method(globalThis,'fetch',async()=>{calls++;return Response.json({success:false,message:'test'});});
  const host=await mount(t,ui.TestDialog,{model});
  change(host.querySelector('input[required]'),'test','input');await ui.nextTick();
  const submit=host.querySelector('.primary-button');assert.ok(submit.disabled);assert.equal(calls,0);
  host.querySelector('input[type=checkbox]').click();await ui.nextTick();assert.equal(submit.disabled,false);
  submit.click();await wait(10);assert.equal(calls,1);assert.ok(submit.disabled);
});
test('chat restores an authenticated image, opens preview, downloads and reuses without resubmission',async t=>{
  const reply=data=>Response.json({success:true,data});
  const messages=[{id:'q',role:'user',content:'draw',imageTaskId:'task',messageType:'TEXT'},
    {id:'a',role:'assistant',content:'',imageTaskId:'task',messageType:'IMAGE',status:'completed'}];
  const calls=[];
  t.mock.method(globalThis,'fetch',async(url,options)=>{
    calls.push(url);
    if(url.includes('/conversations?'))return reply({items:[{id:'c',title:'Images',updatedAt:new Date().toISOString()}],total:1});
    if(url.includes('/messages?'))return reply({items:messages,total:2});
    if(url==='/api/ai/images/tasks/task')return reply({id:'task',modelConfigId:'i',protocol:'OPENAI_IMAGE_GENERATIONS',prompt:'draw',parameters:{n:2},status:'SUCCEEDED',images:[{id:'file',url:'/ai/images/files/task/file',mime:'image/png',width:3,height:2}]});
    if(url==='/api/ai/images/files/task/file') {
      assert.equal(options.headers.Authorization,'Bearer fixture');return new Response(new Blob(['fixture'],{type:'image/png'}));
    }
    return reply({});
  });
  const host=await mount(t,ui.Chat);
  for(let n=0;n<30 && !host.querySelector('.thumbnail');n++) await wait(10);
  const link=host.querySelector('a[download]');assert.ok(link);assert.equal(link.download,'file.png');assert.match(link.href,/^blob:/);
  host.querySelector('.thumbnail').click();await ui.nextTick();assert.equal(host.querySelector('dialog[open] img').src,link.href);
  host.querySelector('dialog[open] button').click();
  const reuse=[...host.querySelectorAll('button')].find(b=>b.textContent.includes('复用参数'));
  reuse.click();await ui.nextTick();assert.equal(host.querySelector('[title="图片创作"]').getAttribute('aria-pressed'),'true');
  assert.equal(host.querySelector('.image-params select').value,'2');assert.equal(host.querySelector('.chat-composer-modern textarea').value,'draw');
  assert.ok(!calls.some(url=>url.includes('/generations')||url.includes('/stream')));
});

const ok=data=>Response.json({success:true,data});
const historyRows=['first','second'].map(id=>({id,title:id,updatedAt:new Date().toISOString()}));
const page=items=>ok({items,total:items.length,pageSize:100});

test('chat keeps the newly selected model and agent mode through optimization and send',async t=>{
  let optimization,sent;
  t.mock.method(globalThis,'fetch',async(url,opts)=>{
    if(url.includes('/conversations?'))return page(historyRows);
    if(url.includes('/messages?'))return page([]);
    if(opts?.method==='PATCH')return ok({...historyRows[0],modelConfigId:'other'});
    if(url==='/api/chat/prompt/optimize'){
      optimization=JSON.parse(opts.body);
      return ok({optimizedPrompt:'创建学习笔记：复习矩阵'});
    }
    if(url==='/api/chat/stream'){
      sent=JSON.parse(opts.body);
      return new Response('event: done\ndata: {}\n\n',{headers:{'Content-Type':'text/event-stream'}});
    }
    return ok({});
  });
  const sol={...text,id:'other',modelId:'gpt-6.2-sol',displayName:'Other',
    routing:{...text.routing,reasoningEfforts:['low']},availableEfforts:['none','xhigh']};
  const host=await mount(t,ui.Chat,{},[model,text,sol]);
  assert.equal(host.querySelector('[aria-label="思考强度"]'),null);
  assert.equal(host.querySelector('.composer-tool[href="/providers"]'),null);
  host.querySelector('.model-selector').click();await ui.nextTick();
  [...host.querySelectorAll('.model-option')].find(el=>el.querySelector('strong').textContent==='Other').click();await wait(10);
  const effort=host.querySelector('[aria-label="思考强度"]');
  assert.equal(effort.disabled,false);
  assert.deepEqual([...effort.options].map(o=>o.value),['','none','xhigh']);
  change(effort,'xhigh','change');await ui.nextTick();
  const agent=[...host.querySelectorAll('button.composer-tool')].find(el=>el.textContent.includes('智能体'));
  agent.click();
  const input=host.querySelector('.chat-composer-modern textarea');
  change(input,'记下复习矩阵','input');await ui.nextTick();
  host.querySelector('[title="优化提示词"]').click();await wait(10);
  assert.equal(optimization.modelId,'other');
  assert.equal(input.value,'创建学习笔记：复习矩阵');
  assert.equal(agent.getAttribute('aria-pressed'),'true');
  host.querySelector('.send-button-modern').click();await wait(10);
  assert.equal(sent.modelConfigId,'other');
  assert.equal(sent.reasoningEffort,'xhigh');
  assert.equal(sent.agentMode,'agent');
  assert.equal(sent.content,'创建学习笔记：复习矩阵');
});

function agentMailbox(t){
  const writes=[];
  const step={taskId:'job',messageId:'answer',taskStatus:'running',step:1,tool:'send_email',status:'waiting',startedAt:new Date().toISOString(),
    confirmation:{id:'ticket',expiresAt:new Date(Date.now()+60000).toISOString(),preview:{收件人:['someone@example.test'],正文:'待审阅的邮件内容'}}};
  t.mock.method(globalThis,'fetch',async (url,opts)=>{
    if(url.includes('/conversations?'))return page(historyRows);
    if(url.includes('/messages?'))return page([{id:'answer',role:'assistant',status:step.taskStatus==='running'?'generating':'completed',content:''}]);
    if(url==='/api/chat/agent/first/steps')return ok([step]);
    if(url==='/api/chat/agent/second/steps')return ok([]);
    if(opts?.method==='POST'){
      const body=JSON.parse(opts.body);
      writes.push([url,body]);
      await wait(5);
      step.status=step.taskStatus=body.approve?'completed':'rejected';
      delete step.confirmation;
      return ok(true);
    }
    return ok({});
  });
  return writes;
}

test('agent restores pending approval only in its conversation and submits a double click once',async t=>{
  const writes=agentMailbox(t);
  const host=await mount(t,ui.Chat);
  assert.match(host.querySelector('.approval').textContent,/someone@example.test/);
  host.querySelectorAll('.conversation-select')[1].click();await wait(10);
  assert.doesNotMatch(host.textContent,/待审阅的邮件内容/);
  host.querySelector('.conversation-select').click();await wait(10);
  const send=host.querySelector('.approval button');
  assert.equal(send.textContent,'确认发送');
  send.click();send.click();await wait(20);
  assert.deepEqual(writes,[['/api/chat/agent/job/confirm/ticket',{approve:true}]]);
  assert.equal(host.querySelector('.approval'),null);
  const restored=await mount(t,ui.Chat);
  assert.match(restored.querySelector('.agent-record').textContent,/已完成/);
  assert.doesNotMatch(restored.textContent,/待审阅的邮件内容/);
});

test('agent cancels the original mail before returning its preview to the composer',async t=>{
  const writes=agentMailbox(t);
  const host=await mount(t,ui.Chat);
  const edit=[...host.querySelectorAll('.approval button')].find(b=>b.textContent==='取消并编辑');
  edit.click();await wait(20);
  assert.deepEqual(writes,[['/api/chat/agent/job/confirm/ticket',{approve:false}]]);
  assert.match(host.querySelector('.chat-composer-modern textarea').value,/待审阅的邮件内容/);
  assert.match(host.querySelector('.agent-record').textContent,/已拒绝/);
  assert.equal(host.querySelector('.approval'),null);
});
test('empty history offers regeneration with the selected reasoning effort',async t=>{
  let sent;
  t.mock.method(globalThis,'fetch',async(url,opts)=>{
    if(url.includes('/conversations?'))return page(historyRows);
    if(url.includes('/messages?'))return page([{id:'a',role:'assistant',content:' ',status:'completed'}]);
    if(url==='/api/chat/regenerate'){
      sent=JSON.parse(opts.body);
      return new Response('event: error\ndata: {"message":"retry"}\n\n',{headers:{'Content-Type':'text/event-stream'}});
    }
    return ok({});
  });
  const chat={...text,routing:{...text.routing,reasoningEfforts:['xhigh','none','high','low']}};
  const host=await mount(t,ui.Chat,{},[model,chat]);
  assert.match(host.textContent,/模型未返回正文/);
  assert.equal(host.querySelector('[aria-label="复制消息"]'),null);
  const picker=host.querySelector('[aria-label="思考强度"]');
  assert.deepEqual([...picker.options].map(o=>o.text),['自动','关闭','低','高','极高']);
  change(picker,'xhigh','change');await ui.nextTick();
  host.querySelector('[aria-label="重新生成回复"]').click();await wait(10);
  assert.equal(sent.reasoningEffort,'xhigh');
});
test('chat shows the server-selected effort and reported reasoning usage during streaming and after reload',async t=>{
  let controller,sent;
  const saved=[];
  t.mock.method(globalThis,'fetch',async(url,opts)=>{
    if(url.includes('/conversations?'))return page(historyRows);
    if(url.includes('/messages?'))return page(saved);
    if(url==='/api/chat/stream'){
      sent=JSON.parse(opts.body);
      return new Response(new ReadableStream({start(c){controller=c;}}),{headers:{'Content-Type':'text/event-stream'}});
    }
    return ok({});
  });
  const chat={...text,routing:{...text.routing,reasoningEfforts:['none','xhigh']}};
  const host=await mount(t,ui.Chat,{},[model,chat]);
  change(host.querySelector('[aria-label="思考强度"]'),'xhigh');
  change(host.querySelector('.chat-composer-modern textarea'),'compare','input');await ui.nextTick();
  host.querySelector('.send-button-modern').click();await wait(10);
  assert.equal(sent.reasoningEffort,'xhigh');
  const emit=(name,data)=>controller.enqueue(new TextEncoder().encode(`event: ${name}\ndata: ${JSON.stringify(data)}\n\n`));
  emit('start',{conversationId:'first',messageId:'answer',taskId:'task',reasoningEffort:'xhigh'});
  emit('delta',{content:'streaming'});await wait(10);
  const meta=()=>host.querySelector('.message-meta').textContent;
  assert.match(meta(),/思考强度：极高/);assert.doesNotMatch(meta(),/未返回|无法据此确认/);
  emit('usage',{reasoningTokens:123});await wait(10);assert.match(meta(),/推理 123 Token/);
  saved.push({id:'answer',role:'assistant',content:'saved reply',status:'completed',reasoningEffort:'xhigh',reasoningTokens:123});
  emit('done',{});controller.close();await wait(10);
  assert.match(host.textContent,/saved reply/);assert.match(meta(),/思考强度：极高/);assert.match(meta(),/推理 123 Token/);
});
test('history distinguishes zero reasoning tokens, missing usage and legacy messages',async t=>{
  const rows=[{reasoningEffort:'xhigh',reasoningTokens:0},{reasoningEffort:'high',reasoningTokens:null},{reasoningEffort:'none'},{}]
    .map((info,i)=>({id:`a${i}`,role:'assistant',status:'completed',content:'answer',...info}));
  t.mock.method(globalThis,'fetch',async url=>{
    if(url.includes('/conversations?'))return page(historyRows);
    if(url.includes('/messages?'))return page(rows);
    return ok({});
  });
  const host=await mount(t,ui.Chat);
  const labels=[...host.querySelectorAll('.message-meta')].map(el=>el.textContent);
  assert.match(labels[0],/推理 0 Token/);assert.doesNotMatch(labels[0],/未返回/);
  assert.doesNotMatch(labels[1],/未返回|0 Token/);
  assert.match(labels[2],/思考强度：关闭/);assert.doesNotMatch(labels[2],/未返回/);
  assert.doesNotMatch(labels[3],/思考强度：|推理/);
});
test('history is positioned before reveal; late layout changes respect reading and switching',async t=>{
  let height=1300, frame, resize, disconnected=0, requests=0;
  window.requestAnimationFrame=fn=>{frame=fn;return 1;};window.cancelAnimationFrame=()=>{};
  globalThis.ResizeObserver=class {constructor(fn){resize=fn;} observe(){} disconnect(){disconnected++;}};
  t.mock.method(globalThis,'fetch',async url=>{
    if(url.includes('/conversations?'))return page(historyRows);
    if(url.includes('/messages?')) {
      requests++;
      if(url.includes('page=2')) return page([{id:'older',role:'user',content:'earlier'}]);
      return ok({items:[{id:'answer',role:'assistant',modelName:'Recorded model',content:'answer'}],total:101,pageSize:100});
    }
    return ok({});
  });
  const host=await mount(t,ui.Chat);
  assert.equal(host.querySelector('[aria-label="思考强度"]'),null);
  assert.equal(host.querySelector('.composer-tool[href="/providers"]'),null);
  t.after(()=>{delete window.requestAnimationFrame;delete window.cancelAnimationFrame;delete globalThis.ResizeObserver;});
  const list=host.querySelector('.chat-message-scroll');
  Object.defineProperties(list,{scrollHeight:{get:()=>height},clientHeight:{value:300}});
  list.scrollTo=()=>assert.fail('no animated scroll');
  assert.ok(list.classList.contains('positioning'));frame();await ui.nextTick();
  assert.equal(list.scrollTop,1300);assert.ok(!list.classList.contains('positioning'));
  const avatar=host.querySelector('.message-avatar img');assert.match(avatar.src,/images\/studyflow-ai-avatar\.png$/);
  height=1800;avatar.dispatchEvent(new window.Event('load'));assert.equal(list.scrollTop,height);
  avatar.dispatchEvent(new window.Event('error'));await ui.nextTick();assert.ok(host.querySelector('.message-avatar svg'));
  list.scrollTop=820;list.dispatchEvent(new window.Event('scroll'));await ui.nextTick();
  height=2100;resize();assert.equal(list.scrollTop,820);
  const anchor=list.querySelector('article');Object.defineProperty(anchor,'offsetTop',{get:()=>list.querySelectorAll('article').length*120});
  host.querySelector('.chat-earlier').click();await wait(10);assert.equal(list.scrollTop,940);
  host.querySelector('.scroll-latest').click();await ui.nextTick();assert.equal(list.scrollTop,2100);
  height=2400;resize();assert.equal(list.scrollTop,height);
  const stale=resize;
  host.querySelectorAll('.conversation-select')[1].click();await wait(10);
  assert.equal(requests,3);assert.ok(disconnected>0);
  const next=host.querySelector('.chat-message-scroll');assert.notEqual(next,list);
  next.scrollTop=15;stale();assert.equal(next.scrollTop,15);
  frame();await ui.nextTick();host.querySelector('[title="图片创作"]').click();await ui.nextTick();
  assert.match(host.querySelector('.message-meta').textContent,/Recorded model/);
});

test('blank drafts do not write history; a delayed SSE start cannot steal the active conversation',async t=>{
  let controller;const writes=[];
  t.mock.method(globalThis,'fetch',async (url,opts)=>{
    if(opts?.method && opts.method!=='GET') writes.push(url);
    if(url.includes('/conversations?'))return page(historyRows);
    if(url.includes('/messages?'))return page([{id:'saved',role:'user',content:'Saved history'}]);
    if(url==='/api/chat/stream') {
      assert.deepEqual(JSON.parse(opts.body),{modelConfigId:'t',content:'new draft'});
      return new Response(new ReadableStream({start(c){controller=c;}}),{headers:{'Content-Type':'text/event-stream'}});
    }
    return ok({});
  });
  const host=await mount(t,ui.Chat);
  const input=()=>host.querySelector('.chat-composer-modern textarea');
  const fresh=()=>host.querySelector('.new-conversation').click();
  fresh();await ui.nextTick();change(input(),'new draft','input');
  host.querySelector('.conversation-select').click();await wait(5);assert.equal(input().value,'');
  fresh();await ui.nextTick();assert.equal(input().value,'new draft');assert.deepEqual(writes,[]);
  assert.equal(host.querySelectorAll('.conversation-item').length,2);
  host.querySelector('.send-button-modern').click();await ui.nextTick();
  host.querySelectorAll('.conversation-select')[1].click();await wait(5);change(input(),'other draft','input');
  controller.enqueue(new TextEncoder().encode('event: start\ndata: {"conversationId":"real","userMessageId":"user","messageId":"answer","taskId":"task"}\n\nevent: delta\ndata: {"content":"private response"}\n\n'));
  await wait(10);assert.equal(host.querySelector('.chat-workspace').dataset.activeConversation,'second');
  assert.equal(input().value,'other draft');assert.doesNotMatch(host.textContent,/private response/);
  assert.equal(host.querySelectorAll('.conversation-item').length,3);
  controller.enqueue(new TextEncoder().encode('event: done\ndata: {}\n\n'));controller.close();await wait(10);
  fresh();await ui.nextTick();assert.equal(input().value,'');assert.deepEqual(writes,['/api/chat/stream']);
});

test('new image sends once, adopts the returned id and honors upstream defaults',async t=>{
  const writes=[];
  t.mock.method(globalThis,'fetch',async (url,opts)=>{
    if(url.includes('/conversations?'))return page(writes.length ? historyRows.slice(0,1) : []);
    if(url.includes('/messages?'))return page([{id:'m',role:'user',content:'landscape'}]);
    if(opts?.method==='POST') {writes.push([url,JSON.parse(opts.body)]);return ok({action:'IMAGE',task:{conversationId:'first',id:'image-task'}});}
    return ok({});
  });
  const host=await mount(t,ui.Chat,{},[text,{...model,id:'other',displayName:'Other'},{...model,defaultImage:true,routing:{...model.routing,defaultParameters:{n:2}}}]);
  host.querySelector('[title="图片创作"]').click();await ui.nextTick();
  const field=host.querySelector('.image-params select');
  assert.equal(field.value,'2');
  field.selectedIndex=0;field.dispatchEvent(new window.Event('change',{bubbles:true}));
  change(host.querySelector('.chat-composer-modern textarea'),'landscape','input');await ui.nextTick();
  const submit=host.querySelector('.send-button-modern');submit.click();submit.click();await wait(15);
  assert.deepEqual(writes,[['/api/chat/dispatch',{modelConfigId:'i',content:'landscape',attachmentIds:[],confirmReferences:false,imageIntent:true,explicitMode:true,parameters:{}}]]);
  assert.equal(host.querySelector('.chat-workspace').dataset.activeConversation,'first');
  assert.equal(host.querySelector('.chat-composer-modern textarea').value,'');
  assert.equal(host.querySelector('[title="图片创作"]').getAttribute('aria-pressed'),'true');
  ui.useProviderStore().models= [text,{...model,id:'other',displayName:'Other'}];await ui.nextTick();
  assert.equal(host.querySelector('.model-selector').textContent,'选择模型');
  assert.equal(writes.length,1);
  ui.useProviderStore().models=[text];await ui.nextTick();
  assert.match(host.textContent,/没有可用的图片模型/);assert.ok(!host.querySelector('[aria-label="图片设置"]'));
});

test('continue editing attaches an image without inference, isolates drafts and rejects incompatible models and files',async t=>{
  const posts=[];
  const previous=globalThis.XMLHttpRequest;
  globalThis.XMLHttpRequest=class {
    upload={};open(){} setRequestHeader(){} abort(){}
    send(file){this.status=200;this.response={data:{id:file.name,name:file.name,mime:file.type,status:'READY'}};this.onload();}
  };
  t.after(()=>{globalThis.XMLHttpRequest=previous;});
  t.mock.method(globalThis,'fetch',async (url,opts)=>{
    if(url.includes('/conversations?'))return page(historyRows);
    if(url.includes('/messages?'))return page(url.includes('/first/')?[{id:'a',role:'assistant',content:'',imageTaskId:'task'}]:[]);
    if(url.endsWith('/tasks/task'))return ok({id:'task',modelConfigId:'i',protocol:'OPENAI_IMAGE_GENERATIONS',prompt:'draw',parameters:{},status:'SUCCEEDED',images:[{id:'file',url:'/image.png',mime:'image/png',width:3,height:2}]});
    if(url.endsWith('/image.png'))return new Response(Buffer.from('89504e470d0a1a0a','hex'),{headers:{'Content-Type':'image/png'}});
    if(url.endsWith('/limits'))return ok({extensions:['png','txt'],image:2048,document:2048,count:4});
    if(opts?.method==='POST'){posts.push([url,JSON.parse(opts.body)]);return ok({action:'IMAGE',task:{id:'job',conversationId:'first'}});}
    return ok({});
  });
  const host=await mount(t,ui.Chat);
  const editor={...model,id:'e',displayName:'Editor',routing:{...model.routing,supportedProtocols:['OPENAI_IMAGE_EDITS'],capabilities:['TEXT_INPUT','IMAGE_INPUT','IMAGE_OUTPUT','IMAGE_EDIT']}};
  ui.useProviderStore().models.push(editor);await ui.nextTick();
  const button=label=>[...host.querySelectorAll('button')].find(el=>el.textContent===label);
  const input=()=>host.querySelector('.chat-composer-modern textarea');
  change(input(),'blue','input');button('继续编辑').click();await wait(10);
  assert.equal(document.activeElement,input());assert.ok(host.querySelector('.chat-file img'));assert.deepEqual(posts,[]);
  assert.equal(host.querySelector('.model-selector').textContent,'Editor');
  host.querySelector('[title="图片创作"]').click();await ui.nextTick();assert.equal(input().value,'blue');assert.ok(host.querySelector('.chat-file'));
  host.querySelectorAll('.conversation-select')[1].click();await wait(5);assert.equal(input().value,'');assert.ok(!host.querySelector('.chat-file'));
  host.querySelector('.conversation-select').click();await wait(5);assert.ok(host.querySelector('.chat-file'));assert.equal(input().value,'blue');
  host.querySelector('[title="图片创作"]').click();await ui.nextTick();
  async function chooseModel(name){host.querySelector('.model-selector').click();await ui.nextTick();[...host.querySelectorAll('.model-option')].find(o=>o.querySelector('strong').textContent===name).click();await ui.nextTick();}
  await chooseModel('Image');assert.match(host.textContent,/不支持参考图/);assert.ok(host.querySelector('.send-button-modern').disabled);
  await chooseModel('Editor');const event=new window.Event('paste',{bubbles:true,cancelable:true});
  Object.defineProperty(event,'clipboardData',{value:{files:[new File(['hello'],'a.txt',{type:'text/plain'})]}});input().dispatchEvent(event);await wait(10);
  assert.match(host.textContent,/仅支持图片附件/);assert.ok(host.querySelector('.send-button-modern').disabled);
  host.querySelector('[aria-label="移除 a.txt"]').click();await ui.nextTick();assert.deepEqual(posts,[]);
  host.querySelector('.send-button-modern').click();await wait(10);assert.equal(posts.length,1);
  assert.equal(posts[0][1].modelConfigId,'e');assert.deepEqual(posts[0][1].attachmentIds,['file.png']);
});
