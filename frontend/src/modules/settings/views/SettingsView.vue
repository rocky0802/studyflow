<script setup lang="ts">
import { BUSINESS_TIME_LABEL } from '@/shared/utils/businessTime';
import { computed, onMounted, onUnmounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import packageInfo from '../../../../package.json';
import AppIcon from '@/shared/components/AppIcon.vue';
import { useProviderStore } from '@/modules/provider/stores/provider.store';
import type { Operation } from '@/modules/provider/types/provider.types';
import SettingsItem from '../components/SettingsItem.vue';
import SettingsSection from '../components/SettingsSection.vue';
import AgentPreferences from '../components/AgentPreferences.vue';
import { modelDefaults } from '../api/settings.api';
import SettingsSidebar from '../components/SettingsSidebar.vue';
import ThemePreview from '../components/ThemePreview.vue';
import WeatherPreferences from '../components/WeatherPreferences.vue';
import NotificationPreferences from '../components/NotificationPreferences.vue';
import ChatToolSettings from '../components/ChatToolSettings.vue';
import LearningPanel from '../components/LearningPanel.vue';
import BrowserPermissions from '../components/BrowserPermissions.vue';
import { useSettingsStore } from '../stores/settings.store';
import { deviceSettings, parseDeviceSettings } from '../utils/deviceSettings';
import type { ThemeMode } from '../types/settings.types';
import '../styles/settings.css';

type SectionId = 'general' | 'appearance' | 'models' | 'chat' | 'search' | 'learning' | 'notifications' | 'storage' | 'privacy' | 'about';

const categories: Array<{ id: SectionId; label: string; icon: 'settings' | 'sun' | 'layers' | 'message' | 'globe' | 'book' | 'bell' | 'file' | 'lock' | 'info' }> = [
  { id: 'general', label: '通用设置', icon: 'settings' }, { id: 'appearance', label: '外观设置', icon: 'sun' }, { id: 'models', label: '模型偏好', icon: 'layers' },
  { id: 'chat', label: '对话设置', icon: 'message' }, { id: 'search', label: '联网搜索', icon: 'globe' }, { id: 'learning', label: '学习偏好', icon: 'book' }, { id: 'notifications', label: '通知设置', icon: 'bell' },
  { id: 'storage', label: '存储与数据', icon: 'file' }, { id: 'privacy', label: '隐私与安全', icon: 'lock' }, { id: 'about', label: '关于软件', icon: 'info' }
];
const modelPreferences = [
  { key: 'chat', label: '默认聊天模型', types: ['chat'] }, { key: 'vision', label: '默认视觉模型', types: ['vision'] },
  { key: 'image', label: '默认图像生成模型', types: ['generate'] },
  { key: 'embedding', label: '默认 Embedding 模型', types: ['embedding'] }, { key: 'rerank', label: '默认 Rerank 模型（可选）', types: ['rerank'] },
  { key: 'asr', label: '默认 ASR 模型', types: ['asr'] }, { key: 'ocr', label: '默认 OCR 模型（可选）', types: ['ocr'] }
] as const;
const colors = ['#5c70e8', '#7962d9', '#128b83', '#d47945', '#d95773', '#427ea8'];
const route = useRoute();
const router = useRouter();
const store = useSettingsStore();
const settings = store.settings;
const activeSection = computed(() => categories.find(category => category.id === route.query.section)?.id ?? 'general');
const searchQuery = ref('');
const toast = ref('');
const privacyOpen = ref(false);
const importInput = ref<HTMLInputElement | null>(null);
const modelStore = useProviderStore();
const modelsReady=ref(false), modelsBusy=ref(false);
async function syncModels(save=false){
  if(modelsBusy.value || save&&!modelsReady.value)return;
  modelsBusy.value=true;
  try {
    const data=await modelDefaults(save?settings.modelPreferences:undefined);
    for(const {key} of modelPreferences)settings.modelPreferences[key]=data[key]??'';
    modelsReady.value=true;
    if(save){await modelStore.refresh();notify('模型偏好已保存至当前账号');}
  }catch(e){notify((e as Error).message);}
  finally{modelsBusy.value=false;}
}
let toastTimer: number | undefined;

const filteredCategories = computed(() => {
  const query = searchQuery.value.trim().toLowerCase();
  return query ? categories.filter(category => category.label.toLowerCase().includes(query)) : categories;
});
const selectedCategory = computed(() => categories.find(category => category.id === activeSection.value) || categories[0]);
function selectCategory(id: string) {
  void router.replace({ query: { ...route.query, section: id === 'general' ? undefined : id } });
}

function notify(message: string) {
  toast.value = message;
  window.clearTimeout(toastTimer);
  toastTimer = window.setTimeout(() => { toast.value = ''; }, 2600);
}

function modelsFor(types: readonly (Operation | 'ocr')[]) {
  return modelStore.available(types[0] === 'ocr' ? 'vision' : types[0]).map(m => ({id:m.id,name:m.displayName}));
}

function exportSettings() {
  const blob = new Blob([JSON.stringify(deviceSettings(settings), null, 2)], { type: 'application/json' });
  const link = document.createElement('a');
  link.href = URL.createObjectURL(blob);
  link.download = 'studyflow-settings-v1.json';
  link.click();
  URL.revokeObjectURL(link.href);
  notify('设置文件已导出');
}

async function importSettings(event: Event) {
  const file = (event.target as HTMLInputElement).files?.[0];
  if (!file) return;
  try {
    if (file.size > 64 * 1024) throw new Error('本机设置文件不能超过 64 KB。');
    const imported = parseDeviceSettings(JSON.parse(await file.text()));
    if (!window.confirm('应用此文件中的本机首页和外观设置？不会修改账号数据。')) return;
    Object.assign(settings.general, imported.general);
    Object.assign(settings.appearance, imported.appearance);
    store.persistSettings();
    notify('设置已导入并应用');
  } catch (error) {
    notify(error instanceof Error ? error.message : '设置文件读取失败');
  } finally {
    if (importInput.value) importInput.value.value = '';
  }
}

function keydown(event: KeyboardEvent) {
  if (event.key === 'Escape') privacyOpen.value = false;
}

watch(() => settings.general.defaultHome, home => localStorage.setItem('studyflow.default-home', home), { immediate: true });

onMounted(() => {
  void store.syncChatSettings().catch(error => notify(error instanceof Error ? error.message : '对话设置读取失败'));
  void modelStore.initialize();
  void syncModels();
  window.addEventListener('keydown', keydown);
});

onUnmounted(() => {
  window.removeEventListener('keydown', keydown);
  window.clearTimeout(toastTimer);
});
</script>

<template>
  <div class="settings-page">
    <div class="settings-page-intro"><div><p>偏好与账户配置</p><h2>系统设置</h2></div><span class="local-save-state"><i></i>外观偏好自动保存</span></div>
    <div class="settings-search"><AppIcon name="search" :size="16" /><input v-model="searchQuery" type="search" placeholder="搜索设置分类..." aria-label="搜索设置分类" /></div>
    <div class="settings-layout">
      <SettingsSidebar :active="activeSection" :items="filteredCategories" @select="selectCategory" />
      <main class="settings-content">
        <header class="settings-content-heading"><div><p>{{ selectedCategory.label }}</p><h2>{{ selectedCategory.label }}</h2></div></header>

        <template v-if="activeSection === 'general'">
          <WeatherPreferences />
          <SettingsSection title="基本偏好" description="设置 StudyFlow 的基础使用方式。">
            <SettingsItem title="界面语言" description="当前仅提供简体中文界面。"><select v-model="settings.general.language" aria-label="界面语言"><option value="zh-CN">简体中文</option><option value="en-US" disabled>English（暂未提供）</option></select></SettingsItem>
            <SettingsItem title="时间显示" description="学习记录和任务时间统一以北京时间展示，不改变已有任务的执行规则。"><span>{{ BUSINESS_TIME_LABEL }}</span></SettingsItem>
            <SettingsItem title="默认首页" description="登录后打开的页面。"><select v-model="settings.general.defaultHome" aria-label="默认首页"><option value="/chat">AI 智能对话</option><option value="/dashboard">学习工作台</option></select></SettingsItem>
            <SettingsItem title="恢复上次访问页面" description="登录后返回最近访问的业务页面。"><button class="switch" type="button" role="switch" :aria-checked="settings.general.restoreLastPage" @click="settings.general.restoreLastPage = !settings.general.restoreLastPage"><i></i></button></SettingsItem>
            <SettingsItem title="删除前确认" description="此偏好将在删除操作接入后生效。"><button class="switch" type="button" role="switch" :aria-checked="settings.general.confirmDelete" @click="settings.general.confirmDelete = !settings.general.confirmDelete"><i></i></button></SettingsItem>
          </SettingsSection>
        </template>

        <template v-else-if="activeSection === 'appearance'">
          <SettingsSection title="主题" description="主题会立即作用于整个 StudyFlow 工作区，并保存在本机。">
            <div class="theme-previews"><ThemePreview v-for="mode in (['light', 'dark', 'system'] as ThemeMode[])" :key="mode" :mode="mode" :active="settings.appearance.theme === mode" @select="store.setTheme" /></div>
            <SettingsItem title="强调色" description="应用于导航选中状态和主要操作。"><div class="accent-picker"><button v-for="color in colors" :key="color" type="button" :style="{ '--swatch': color }" :aria-label="`强调色 ${color}`" :aria-pressed="settings.appearance.accentColor === color" :class="{ active: settings.appearance.accentColor === color }" @click="settings.appearance.accentColor = color"></button><input v-model="settings.appearance.accentColor" type="color" aria-label="自定义强调色" /></div></SettingsItem>
            <SettingsItem title="界面字体大小" description="12～20px，默认 14px。调整导航、文档、笔记、表格与控件。"><div class="range-setting"><input v-model.number="settings.appearance.fontSize" type="range" min="12" max="20" step="1" aria-label="界面字体大小" /><output>{{ settings.appearance.fontSize }} px</output></div></SettingsItem>
            <SettingsItem title="聊天内容字号" description="调整对话与知识问答的消息正文，不改变导航、按钮或输入框。"><select v-model.number="settings.appearance.chatFontSize" aria-label="聊天内容字号"><option :value="14">紧凑 · 14px</option><option :value="16">标准 · 16px</option><option :value="18">舒适 · 18px</option><option :value="20">大字体 · 20px</option></select></SettingsItem>
            <SettingsItem title="紧凑布局" description="减少导航与列表项目之间的间距。"><button class="switch" type="button" role="switch" :aria-checked="settings.appearance.compactLayout" @click="settings.appearance.compactLayout = !settings.appearance.compactLayout"><i></i></button></SettingsItem>
            <SettingsItem title="侧边栏默认展开" description="修改后立即更新主导航显示状态。"><button class="switch" type="button" role="switch" :aria-checked="settings.appearance.sidebarDefaultExpanded" @click="settings.appearance.sidebarDefaultExpanded = !settings.appearance.sidebarDefaultExpanded"><i></i></button></SettingsItem>
            <SettingsItem title="界面动画" description="关闭后将减少转场和加载动画。"><button class="switch" type="button" role="switch" :aria-checked="settings.appearance.animations" @click="settings.appearance.animations = !settings.appearance.animations"><i></i></button></SettingsItem>
          </SettingsSection>
          <button class="subtle-action reset-appearance" type="button" @click="settings.appearance = { ...store.defaultSettings.appearance }">恢复默认外观</button>
        </template>

        <template v-else-if="activeSection === 'models'">
          <SettingsSection title="默认模型" description="用于新对话和未指定模型的业务。智能体和提示词优化跟随当前对话，独立 OCR 未指定时使用视觉模型。">
            <SettingsItem v-for="p in modelPreferences" :key="p.key" :title="p.label"><div class="model-select-wrap">
              <select v-model="settings.modelPreferences[p.key]" :disabled="!modelsReady||modelsBusy" :aria-label="p.label">
                <option value="">未指定</option>
                <option v-if="settings.modelPreferences[p.key]&&!modelsFor(p.types).some(m=>m.id===settings.modelPreferences[p.key])" :value="settings.modelPreferences[p.key]" disabled>已选模型不可用</option>
                <option v-for="m in modelsFor(p.types)" :key="m.id" :value="m.id">{{ m.name }}</option>
              </select><RouterLink to="/providers" class="inline-link">配置模型 <AppIcon name="external" :size="13" /></RouterLink>
            </div></SettingsItem>
            <button class="secondary-button" type="button" :disabled="modelsBusy" @click="syncModels(modelsReady)">{{modelsBusy?'正在处理…':modelsReady?'保存模型偏好':'重新加载'}}</button>
          </SettingsSection>
        </template>

        <ChatToolSettings v-else-if="activeSection === 'search'" key="search" section="search" />

        <template v-else-if="activeSection === 'chat'">
          <ChatToolSettings key="optimizer" section="optimizer"/>
          <AgentPreferences />
          <SettingsSection title="发送与生成" description="快捷键立即生效；保存的请求偏好用于后续生成。">
            <SettingsItem title="发送快捷键" description="支持中文输入法组合输入。"><select v-model="settings.chat.sendShortcut"><option value="enter">Enter 发送</option><option value="ctrl-enter">Ctrl + Enter 发送</option></select></SettingsItem>
            <SettingsItem title="默认流式输出" description="普通文本对话开启时逐段显示，关闭后等待模型返回完整回复。智能体工具调用独立运行。"><button class="switch" type="button" role="switch" :aria-checked="settings.chat.streaming" @click="settings.chat.streaming = !settings.chat.streaming"><i></i></button></SettingsItem>
            <SettingsItem title="自动生成会话标题" description="使用普通文本对话的首条消息作为标题。关闭后保留默认标题，可手动重命名。"><button class="switch" type="button" role="switch" :aria-checked="settings.chat.autoTitle" @click="settings.chat.autoTitle = !settings.chat.autoTitle"><i></i></button></SettingsItem>
          </SettingsSection>
          <SettingsSection title="消息显示" description="调整 AI 消息的显示方式，不会改写已保存的正文。">
            <SettingsItem title="Markdown 渲染" description="支持代码块、列表等内容的格式化显示。"><button class="switch" type="button" role="switch" :aria-checked="settings.chat.markdown" @click="settings.chat.markdown = !settings.chat.markdown"><i></i></button></SettingsItem>
            <SettingsItem title="数学公式渲染" description="开启 Markdown 后，在 AI 回复中显示由 $ 或 $$ 包围的公式，代码块保持原样。"><button class="switch" type="button" role="switch" :disabled="!settings.chat.markdown" :aria-checked="settings.chat.math" @click="settings.chat.math = !settings.chat.math"><i></i></button></SettingsItem>
            <SettingsItem title="代码语法高亮" description="目前保留代码块格式，尚不支持分语言着色。"><span class="inline-note">暂不可用</span></SettingsItem>
            <SettingsItem title="显示模型名称" description="AI 消息保留生成时模型展示名称。"><button class="switch" type="button" role="switch" :aria-checked="settings.chat.showModel" @click="settings.chat.showModel = !settings.chat.showModel"><i></i></button></SettingsItem>
            <SettingsItem title="显示 Token 用量" description="展示上游返回并保存的输入、输出 Token；未返回时明确显示用量未提供。"><button class="switch" type="button" role="switch" :aria-checked="settings.chat.showTokens" @click="settings.chat.showTokens = !settings.chat.showTokens"><i></i></button></SettingsItem>
            <SettingsItem title="显示响应耗时" description="当前没有持久化每条回复的耗时数据。"><span class="inline-note">暂不可用</span></SettingsItem>
          </SettingsSection>
          <SettingsSection title="默认提示词与参数" description="保存后供后续模型请求使用。">
            <SettingsItem title="系统提示词" description="为未来的聊天会话设置默认指导内容。"><textarea v-model="settings.chat.systemPrompt" rows="3" placeholder="例如：请用清晰、分步骤的方式帮助我学习。" /></SettingsItem>
            <SettingsItem title="Temperature" description="留空时使用模型配置默认值。"><div class="range-setting"><input :value="settings.chat.temperature ?? ''" type="number" min="0" max="2" step="0.1" placeholder="模型默认" @input="settings.chat.temperature = ($event.target as HTMLInputElement).value === '' ? null : Number(($event.target as HTMLInputElement).value)" /><button type="button" @click="settings.chat.temperature = null">自动</button></div></SettingsItem>
            <SettingsItem title="Top P" description="留空时使用模型配置默认值。"><div class="range-setting"><input :value="settings.chat.topP ?? ''" type="number" min="0" max="1" step="0.05" placeholder="模型默认" @input="settings.chat.topP = ($event.target as HTMLInputElement).value === '' ? null : Number(($event.target as HTMLInputElement).value)" /><button type="button" @click="settings.chat.topP = null">自动</button></div></SettingsItem>
            <SettingsItem title="上下文窗口" description="留空时按模型能力配置或保守预算选择。"><input v-model.number="settings.chat.contextWindow" type="number" min="256" max="2000000" step="256" placeholder="自动" /></SettingsItem>
            <SettingsItem title="最大输出 Token" description="留空时使用模型配置默认值。"><input v-model.number="settings.chat.maxOutputTokens" type="number" min="1" max="32768" placeholder="自动" /></SettingsItem>
            <SettingsItem title="上下文管理策略" description="普通文本对话按预算保留完整历史轮次。平衡最多 12 轮，最近 4 轮，更多 30 轮；智能最多 30 轮且只用剩余预算的一半，不生成摘要。"><select v-model="settings.chat.contextStrategy"><option value="balanced">平衡模式</option><option value="recent">优先最近消息</option><option value="full">保留更多上下文</option><option value="smart">智能模式</option></select></SettingsItem>
          </SettingsSection>
        </template>

        <LearningPanel v-else-if="activeSection === 'learning'" @notice="notify" />

        <NotificationPreferences v-else-if="activeSection === 'notifications'" />

        <template v-else-if="activeSection === 'storage'">
          <SettingsSection title="设置文件">
            <SettingsItem title="导出本机设置 JSON" description="仅包含首页和外观设置，不含凭证、聊天或账号配置。"><button class="subtle-action" type="button" @click="exportSettings"><AppIcon name="download" :size="14" /> 导出</button></SettingsItem>
            <SettingsItem title="导入本机设置 JSON" description="验证首页和外观字段后应用，不覆盖账号配置。"><button class="subtle-action" type="button" @click="importInput?.click()"><AppIcon name="upload" :size="14" /> 选择文件</button><input ref="importInput" class="hidden-input" type="file" accept="application/json,.json" @change="importSettings" /></SettingsItem>
            <SettingsItem title="学习数据管理" description="查看账号统计、导出支持的数据或按业务清理。"><RouterLink class="inline-link" to="/profile?tab=data">管理学习数据</RouterLink></SettingsItem>
            <SettingsItem title="历史对话导出" description="按个人数据导出上限生成 JSON，不包含附件。"><RouterLink class="inline-link" to="/profile?tab=data&amp;export=conversations">导出对话</RouterLink></SettingsItem>
            <SettingsItem title="学习笔记导出" description="批量导出未删除的笔记。单篇 Markdown 请在笔记页下载。"><RouterLink class="inline-link" to="/profile?tab=data&amp;export=notes">导出笔记</RouterLink></SettingsItem>
            <SettingsItem title="历史数据清理" description="分别管理对话、本机录音、笔记和 OCR 文档。"><RouterLink class="inline-link" to="/profile?tab=data&amp;action=cleanup">查看清理选项</RouterLink></SettingsItem>
          </SettingsSection>
          <SettingsSection title="数据同步"><SettingsItem title="学习偏好与记忆" description="随账户同步，不包含在设备设置导入和导出中。"><button class="subtle-action" @click="selectCategory('learning')">管理学习偏好</button></SettingsItem></SettingsSection>
        </template>

        <template v-else-if="activeSection === 'privacy'">
          <BrowserPermissions />
          <SettingsSection title="数据与账户安全">
            <div class="privacy-note"><AppIcon name="info" :size="17" /><p>连接第三方 AI 模型时，你提交的提示词和相关资料可能会发送到所配置的服务商。请避免提交密码、密钥或其他敏感信息。StudyFlow 不会在导出的设置文件中包含凭证。</p></div>
            <SettingsItem title="登录设备管理" description="查看并撤销有效登录会话。"><RouterLink class="inline-link" to="/profile?tab=security">管理设备</RouterLink></SettingsItem>
            <SettingsItem title="修改密码"><RouterLink class="inline-link" to="/profile?tab=security&amp;action=password">修改密码</RouterLink></SettingsItem>
            <SettingsItem title="找回密码" description="提前验证登录邮箱。忘记密码时，从登录页申请 10 分钟内有效的验证码。"><RouterLink class="inline-link" to="/profile?tab=security">管理验证邮箱</RouterLink></SettingsItem>
            <SettingsItem title="个性化学习记忆授权"><button class="subtle-action" type="button" @click="selectCategory('learning')">管理记忆</button></SettingsItem>
            <SettingsItem title="隐私说明"><button class="subtle-action" type="button" :aria-expanded="privacyOpen" aria-controls="privacy-disclosure" @click="privacyOpen = !privacyOpen">{{ privacyOpen ? '收起隐私说明' : '查看隐私说明' }}</button></SettingsItem>
            <div v-show="privacyOpen" id="privacy-disclosure" class="privacy-note"><div>
              <p>账号资料、学习偏好、笔记、对话和任务等由 StudyFlow 后端按账号保存。此设备上的录音及本机偏好不会自动成为账号数据。</p>
              <p>使用 AI 时，所选供应商会收到完成请求所需的提示词、上下文和相关资料。经授权后，适用请求可使用学习档案及长期记忆。关闭记忆会停止提取和注入；清空不删除原始对话等资料。</p>
              <p>麦克风、摄像头和通知由浏览器控制。启用邮箱集成或 QQ Bot 时，相应信息按功能所需与邮箱服务或 QQ 平台交互；请妥善保管授权凭据。</p>
              <p>可在个人中心导出支持的个人数据或确认后清理指定记录。导出不包含凭据；后台滚动运行日志默认保留当天及前 4 天，不因此删除学习数据或任务历史。</p>
            </div></div>
          </SettingsSection>
        </template>

        <template v-else-if="activeSection === 'about'">
          <SettingsSection title="StudyFlow 学流">
            <div class="about-brand"><span class="about-logo">S</span><div><strong>StudyFlow 学流</strong><p>面向大学生的 AI 学习生产力平台。</p></div></div>
            <SettingsItem title="项目版本"><span class="version-value">v{{ packageInfo.version }}</span></SettingsItem>
            <SettingsItem title="技术栈"><span class="tech-stack">Vue 3 · TypeScript · Vite · Vue Router · Pinia</span></SettingsItem>
            <SettingsItem title="开源依赖许可" description="前端直接运行依赖，版本以本次构建的锁文件为准。"><details><summary class="inline-link">查看依赖清单</summary>
              <p>MIT：Vue 3.5.48、Vue Router 4.6.5、Pinia 4.1.1、Marked 18.4.4、KaTeX 0.19.1</p>
              <p>DOMPurify 3.5.2：MPL-2.0 或 Apache-2.0</p>
            </details></SettingsItem>
            <SettingsItem title="项目更新日志"><details><summary class="inline-link">查看当前版本变化</summary>
              <p>账号：已验证邮箱可找回密码。重置成功后，所有设备需要重新登录。</p>
              <p>数据：统计和导出排除已删除的定时任务和笔记。JSON 副本保留 24 小时，不是完整备份。</p>
              <p>对话：普通文本对话支持流式开关、首条消息标题和历史轮次策略。</p>
            </details></SettingsItem>
          </SettingsSection>
        </template>

        <footer v-if="['models', 'chat'].includes(activeSection)" class="settings-save-bar">{{activeSection==='models'?'模型服务请在模型服务页面配置':'对话设置保存在账号中'}} <template v-if="activeSection==='chat'"><button class="subtle-action" type="button" :disabled="store.chatSaving" @click="store.resetChat().then(()=>notify('已恢复默认对话设置')).catch(e=>notify(e.message))">恢复默认</button><button class="save-button" type="button" :disabled="store.chatSaving" @click="store.saveChat().then(()=>notify('对话设置已保存')).catch(e=>notify(e.message))">{{store.chatSaving?'保存中…':'保存对话设置'}}</button></template></footer>
      </main>
    </div>

    <Transition name="settings-toast"><div v-if="toast" class="settings-toast" role="status">{{ toast }}</div></Transition>
  </div>
</template>
<style scoped>
details { max-width: min(360px, 100%); white-space: normal; overflow-wrap: anywhere; }
summary { cursor: pointer; }
details p { margin: 8px 0 0; line-height: 1.6; color: var(--text-secondary); }
</style>
