<script setup lang="ts">
import { timeZoneLabel } from '@/shared/utils/businessTime';
import { computed, onMounted, onUnmounted, ref, watch } from 'vue';
import { notificationRequest as apiRequest } from '@/modules/notification/api/transport';
import { useNotificationStore } from '@/modules/notification/stores/notification.store';
import { permission, quietNow } from '@/modules/notification/services/notification-stream';
import { statusLabels } from '@/modules/notification/utils/notification.utils';
import SettingsItem from './SettingsItem.vue';
import SettingsSection from './SettingsSection.vue';

const emit=defineEmits<{ 'permission-change': [] }>();
const store=useNotificationStore();
const p=computed(()=>store.preferences);
const channels=computed(()=>store.channels);
const saving=computed(()=>store.saving);
void store.openPreferences();
// A reset while this tab is visible must not leave it idle without a result.
watch(()=>!p.value && !store.settingsLoading && !store.settingsError && !saving.value, idle=>{
  if(idle) void store.openPreferences();
});
const selectedBot=computed(()=>{
  const bots=channels.value?.bots??[];
  return bots.length===1?bots[0]?.id:bots.find(b=>b.id===p.value?.botId)?.id;
});
const device=ref(permission()),asking=ref(false),testing=ref(false),feedback=ref('');
const deviceLabel=computed(()=>({insecure:'当前地址不是安全上下文，仅支持站内提醒。',unsupported:'当前浏览器不支持桌面通知。',
  denied:'权限已拒绝，请在浏览器网站设置中重新允许。',granted:'当前设备已授权。',default:'当前设备尚未授权。'})[device.value]);
const zones=Array.from(new Set(['Asia/Shanghai','UTC',...(Intl.supportedValuesOf?.('timeZone')||[])]));
const start=ref(''),end=ref('');
let version=0;
const refresh=()=>{device.value=permission();};
watch([()=>p.value?.start,()=>p.value?.end],()=>{start.value=p.value?.start||'';end.value=p.value?.end||'';},{immediate:true});
watch(()=>Boolean(p.value),ready=>{
  version++;feedback.value='';testing.value=false;
  if(ready) void store.loadChannels();
},{immediate:true});
onMounted(()=>window.addEventListener('focus',refresh));
onUnmounted(()=>{version++;window.removeEventListener('focus',refresh);});
async function authorize() {
  if(asking.value||permission()!=='default') return;
  asking.value=true;
  try { await Notification.requestPermission(); refresh();emit('permission-change'); }
  catch { feedback.value='通知授权失败，请检查浏览器设置。'; }
  finally { asking.value=false; }
}
function testBrowser() {
  refresh();if(!p.value?.browser||device.value!=='granted') return;
  if(quietNow(p.value)) { feedback.value='当前处于免打扰时段。';return; }
  try { new Notification('StudyFlow',{body:'浏览器通知测试',silent:true,tag:'studyflow-test'});feedback.value='已调用当前浏览器的通知功能。'; }
  catch { feedback.value='当前设备无法显示桌面通知，请检查系统设置。'; }
}
async function testEmail() {
  if(testing.value||!p.value?.email||!window.confirm(`确认通过所选 SMTP 账户向 ${p.value.recipient} 发送一封真实测试邮件？`)) return;
  const scope=version;testing.value=true;feedback.value='正在提交…';
  try {
    const id=await apiRequest<string>('/notification-channels/test',{method:'POST',body:JSON.stringify({channel:'email'})});
    for(let i=0;i<8&&scope===version;i++) {
      const state=await apiRequest<string>(`/notification-channels/test/${encodeURIComponent(id)}`);
      if(scope!==version) return;
      feedback.value=statusLabels[state]||'尚未确认发送状态';
      if(!['PENDING','SENDING'].includes(state)) break;
      await new Promise(resolve=>setTimeout(resolve,2000));
    }
  } catch(e) { if(scope===version) feedback.value=(e as Error).message; }
  finally { if(scope===version) testing.value=false; }
}
function reset() { if(window.confirm('恢复默认通知设置并关闭外部渠道？历史消息不会被删除。')) void store.savePreferences(); }
const select=(event:Event)=>(event.target as HTMLSelectElement).value;
</script>

<template>
  <p v-if="store.settingsError" role="alert">{{store.settingsError}} <button class="subtle-action" @click="store.openPreferences()">重新加载</button></p>
  <p v-else-if="!p && store.settingsLoading" role="status">正在读取通知设置…</p>
  <p v-else-if="!p" role="alert">通知设置加载已中断。 <button class="subtle-action" @click="store.openPreferences()">重新加载</button></p>
  <template v-if="p">
    <SettingsSection title="通知渠道" description="更改自动保存至当前账号。关闭站内通知不影响历史记录，密码及邮箱等安全变更仍会保留。">
      <SettingsItem title="站内通知"><button role="switch" class="switch" aria-label="站内通知" :aria-checked="p.inApp" :disabled="saving" @click="store.savePreferences({inApp:!p.inApp})"><i/></button></SettingsItem>
      <SettingsItem title="浏览器通知" :description="deviceLabel+' 仅页面在线时提醒，不提供离线推送。'">
        <button v-if="device==='default'" :disabled="asking" class="subtle-action" @click="authorize">请求通知权限</button>
        <button v-if="device==='granted'&&p.browser" class="subtle-action" @click="testBrowser">测试通知</button>
        <button class="switch" role="switch" aria-label="浏览器通知" :disabled="saving||(!p.browser&&device!=='granted')" :aria-checked="p.browser" @click="store.savePreferences({browser:!p.browser})"><i/></button>
      </SettingsItem>
      <SettingsItem title="消息提示音" description="仅新站内消息提示，浏览器可能要求先与页面互动。"><button class="switch" role="switch" aria-label="消息提示音" :disabled="saving" :aria-checked="p.sound" @click="store.savePreferences({sound:!p.sound})"><i/></button></SettingsItem>
      <p v-if="store.channelError" role="alert">{{store.channelError}} <button class="subtle-action" @click="store.loadChannels">重试渠道查询</button></p>
      <template v-else-if="channels">
        <SettingsItem title="QQ Bot 通知" :description="channels.qqReason">
          <select :value="selectedBot||''" :disabled="saving||!channels.qqAvailable" aria-label="选择机器人" @change="store.savePreferences({botId:select($event)})"><option disabled value="">选择机器人</option><option v-for="b in channels.bots" :key="b.id" :value="b.id">{{b.label}} · 在线</option></select>
          <RouterLink to="/bot" class="inline-link">管理机器人</RouterLink>
          <button class="switch" role="switch" aria-label="QQ Bot 通知" :disabled="saving||(!p.qqBot&&!selectedBot)" :aria-checked="p.qqBot" @click="store.savePreferences(p.qqBot?{qqBot:false}:{qqBot:true,botId:selectedBot})"><i/></button>
        </SettingsItem>
        <SettingsItem title="发件账户" description="复用邮件收发中的 SMTP 配置。连接状态来自上次邮箱同步，不代表可投递。">
          <select :value="p.accountId" :disabled="saving" aria-label="选择发件账户" @change="store.savePreferences({accountId:select($event),email:false})"><option value="">选择发件账户</option><option v-for="a in channels.accounts" :key="a.id" :value="a.id">{{a.label}} · {{a.status}}</option></select>
          <RouterLink to="/mail" class="inline-link">管理邮箱</RouterLink>
        </SettingsItem>
        <SettingsItem title="邮件通知" :description="channels.verifiedEmail?'开启后仅向已验证的本人邮箱 '+channels.verifiedEmail+' 发送事件标题和时间。':'请在个人中心验证收件邮箱。'">
          <RouterLink to="/profile" class="inline-link">设置收件邮箱</RouterLink>
          <button v-if="p.email" class="subtle-action" :disabled="testing||saving" @click="testEmail">{{testing?'查询中…':'发送测试邮件'}}</button>
          <button class="switch" role="switch" aria-label="邮件通知" :aria-checked="p.email" :disabled="saving||(!p.email&&(!p.accountId||!channels.verifiedEmail))" @click="store.savePreferences({email:!p.email,recipient:channels.verifiedEmail})"><i/></button>
        </SettingsItem>
      </template>
      <p v-else role="status">正在查询邮箱和机器人…</p>
      <p v-if="feedback" role="status">{{feedback}}</p>
    </SettingsSection>
    <SettingsSection title="免打扰时段" description="站内消息正常记录。期间不响铃、不弹窗，邮件延后并跳过过期提醒。">
      <SettingsItem title="开启免打扰"><button role="switch" class="switch" aria-label="开启免打扰" :disabled="saving" :aria-checked="p.quiet" @click="store.savePreferences({quiet:!p.quiet})"><i/></button></SettingsItem>
      <SettingsItem title="免打扰时间" :description="start>end?'结束时间为次日':'按所选时区执行'">
        <div class="time-range"><input v-model="start" type="time" aria-label="开始时间"/> 至 <input v-model="end" type="time" aria-label="结束时间"/></div>
        <button class="subtle-action" :disabled="saving||!start||!end||start===end||(start===p.start&&end===p.end)" @click="store.savePreferences({start,end})">保存时段</button>
      </SettingsItem>
      <SettingsItem title="消息与免打扰时区"><select aria-label="通知时区" :value="p.timezone" :disabled="saving" @change="store.savePreferences({timezone:select($event)})"><option v-for="zone in zones" :key="zone" :value="zone">{{timeZoneLabel(zone)}}</option></select></SettingsItem>
    </SettingsSection>
    <SettingsSection title="通知事件" description="学习提醒来自你创建的定时任务。模型与机器人异常包含恢复提醒，图片生成包含编辑。邮件事件不转发至邮件渠道。">
      <SettingsItem v-for="(label,key) in p.labels" :key="key" :title="label">
        <button role="switch" class="switch" :aria-label="label" :aria-checked="p.events[key]" :disabled="saving" @click="store.savePreferences({events:{[key]:!p.events[key]}})"><i/></button>
      </SettingsItem>
      <SettingsItem title="暂不可用" description="独立学习计划到期、独立 OCR 批次与系统公告暂无服务端事件。"><button class="subtle-action" :disabled="saving" @click="reset">恢复默认通知设置</button></SettingsItem>
    </SettingsSection>
  </template>
</template>

<style scoped>
select {max-width:min(100%,260px);color:var(--text);background:var(--surface);border:1px solid var(--line);border-radius:7px;padding:7px;}
p {font-size:var(--font-size-sm);color:var(--text-secondary);padding:10px 16px;overflow-wrap:anywhere;}
[role=alert] {color:var(--danger,#c34450);}
:deep(.settings-item-control) {flex-wrap:wrap;min-width:0;}
@media(max-width:680px){:deep(.settings-item){flex-wrap:wrap;}select{max-width:70vw;}}
</style>
