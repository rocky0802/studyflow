<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import packageInfo from '../../../../package.json';
import AppIcon from '@/shared/components/AppIcon.vue';
import SettingsItem from '../components/SettingsItem.vue';
import SettingsSection from '../components/SettingsSection.vue';
import SettingsSidebar from '../components/SettingsSidebar.vue';
import ThemePreview from '../components/ThemePreview.vue';
import WeatherPreferences from '../components/WeatherPreferences.vue';
import { saveSettingsMock } from '../api/settings.api';
import { normalizeImportedSettings, useSettingsStore } from '../stores/settings.store';
import type { AppSettings, ThemeMode } from '../types/settings.types';
import '../styles/settings.css';

type SectionId = 'general' | 'appearance' | 'models' | 'chat' | 'learning' | 'notifications' | 'storage' | 'privacy' | 'about';
type PermissionState = 'checking' | 'granted' | 'denied' | 'prompt' | 'unsupported';
type SettingModel = { id: string; name: string; type: string; capabilities?: string[]; enabled?: boolean };

const categories: Array<{ id: SectionId; label: string; icon: 'settings' | 'sun' | 'layers' | 'message' | 'book' | 'bell' | 'file' | 'lock' | 'info' }> = [
  { id: 'general', label: '通用设置', icon: 'settings' }, { id: 'appearance', label: '外观设置', icon: 'sun' }, { id: 'models', label: '模型偏好', icon: 'layers' },
  { id: 'chat', label: '对话设置', icon: 'message' }, { id: 'learning', label: '学习偏好', icon: 'book' }, { id: 'notifications', label: '通知设置', icon: 'bell' },
  { id: 'storage', label: '存储与数据', icon: 'file' }, { id: 'privacy', label: '隐私与安全', icon: 'lock' }, { id: 'about', label: '关于软件', icon: 'info' }
];
const modelPreferences = [
  { key: 'chat', label: '默认聊天模型', types: ['chat'] }, { key: 'vision', label: '默认视觉模型', types: ['vision', 'chat'] },
  { key: 'embedding', label: '默认 Embedding 模型', types: ['embedding'] }, { key: 'rerank', label: '默认 Rerank 模型', types: ['rerank'] },
  { key: 'asr', label: '默认 ASR 模型', types: ['asr'] }, { key: 'ocr', label: '默认 OCR 模型', types: ['ocr'] },
  { key: 'summary', label: '默认知识总结模型', types: ['chat'] }, { key: 'bot', label: '默认 QQ Bot 模型', types: ['chat'] }, { key: 'scheduler', label: '默认定时任务模型', types: ['chat'] }
] as const;
const colors = ['#5c70e8', '#7962d9', '#128b83', '#d47945', '#d95773', '#427ea8'];
const route = useRoute();
const router = useRouter();
const store = useSettingsStore();
const settings = store.settings;
const activeSection = ref<SectionId>('general');
const searchQuery = ref('');
const toast = ref('');
const businessSaved = ref(false);
const modal = ref<'cache' | 'reset' | 'import' | null>(null);
const importInput = ref<HTMLInputElement | null>(null);
const browserPermission = ref<PermissionState>('checking');
const microphonePermission = ref<PermissionState>('checking');
const cameraPermission = ref<PermissionState>('checking');
const configuredModels = ref<SettingModel[]>([]);
const initialBusinessJson = ref('');
const cacheSize = ref(0);
let toastTimer: number | undefined;

const filteredCategories = computed(() => {
  const query = searchQuery.value.trim().toLowerCase();
  return query ? categories.filter(category => category.label.toLowerCase().includes(query)) : categories;
});
const selectedCategory = computed(() => categories.find(category => category.id === activeSection.value) || categories[0]);
const businessJson = computed(() => JSON.stringify({ modelPreferences: settings.modelPreferences, chat: settings.chat, learning: settings.learning, notifications: settings.notifications }));
const hasUnsavedBusinessSettings = computed(() => businessJson.value !== initialBusinessJson.value);
const notificationPermissionLabel = computed(() => permissionLabel(browserPermission.value));
const permissionColors: Record<PermissionState, string> = { checking: 'neutral', granted: 'success', denied: 'danger', prompt: 'neutral', unsupported: 'neutral' };

function selectCategory(id: string) {
  activeSection.value = id as SectionId;
  router.replace({ query: { ...route.query, section: id } });
}

function notify(message: string) {
  toast.value = message;
  window.clearTimeout(toastTimer);
  toastTimer = window.setTimeout(() => { toast.value = ''; }, 2600);
}

function permissionLabel(permission: PermissionState) {
  return ({ checking: '读取中', granted: '已授权', denied: '已拒绝', prompt: '尚未授权', unsupported: '浏览器不支持查询' })[permission];
}

async function refreshPermissions() {
  browserPermission.value = typeof Notification === 'undefined' ? 'unsupported' : Notification.permission === 'default' ? 'prompt' : Notification.permission;
  if (!navigator.permissions?.query) {
    microphonePermission.value = 'unsupported';
    cameraPermission.value = 'unsupported';
    return;
  }
  const queryPermission = async (name: PermissionName): Promise<PermissionState> => {
    try {
      const result = await navigator.permissions.query({ name });
      return result.state;
    } catch {
      return 'unsupported';
    }
  };
  microphonePermission.value = await queryPermission('microphone' as PermissionName);
  cameraPermission.value = await queryPermission('camera' as PermissionName);
}

async function requestBrowserNotifications() {
  if (typeof Notification === 'undefined') {
    settings.notifications.browser = false;
    notify('当前浏览器不支持通知');
    return;
  }
  const permission = await Notification.requestPermission();
  browserPermission.value = permission === 'default' ? 'prompt' : permission;
  settings.notifications.browser = permission === 'granted';
  notify(permission === 'granted' ? '浏览器通知已授权' : permission === 'denied' ? '浏览器通知被拒绝，可在浏览器设置中修改' : '尚未授权浏览器通知');
}

function readConfiguredModels() {
  try {
    const parsed: unknown = JSON.parse(localStorage.getItem('studyflow.models.v1') || '[]');
    if (!Array.isArray(parsed)) return [];
    return parsed.filter((model): model is SettingModel => Boolean(model && typeof model === 'object' && 'id' in model && 'name' in model && 'type' in model));
  } catch {
    return [];
  }
}

function modelsFor(types: readonly string[]) {
  return configuredModels.value.filter(model => model.enabled !== false && (types.includes(model.type.toLowerCase()) || model.capabilities?.some(capability => types.includes(capability.toLowerCase()))));
}

function countCache() {
  const prefixes = ['studyflow.chat.', 'studyflow.knowledge.', 'studyflow.recording.', 'studyflow.ocr.', 'studyflow.notes.'];
  let bytes = 0;
  for (let index = 0; index < localStorage.length; index += 1) {
    const key = localStorage.key(index);
    if (key && prefixes.some(prefix => key.startsWith(prefix))) bytes += (key.length + (localStorage.getItem(key)?.length || 0)) * 2;
  }
  return bytes;
}

const formattedCacheSize = computed(() => cacheSize.value < 1024 ? `${cacheSize.value} B` : cacheSize.value < 1024 ** 2 ? `${(cacheSize.value / 1024).toFixed(1)} KB` : `${(cacheSize.value / 1024 ** 2).toFixed(2)} MB`);

function clearAppCache() {
  const prefixes = ['studyflow.chat.', 'studyflow.knowledge.', 'studyflow.recording.', 'studyflow.ocr.', 'studyflow.notes.'];
  const keys: string[] = [];
  for (let index = 0; index < localStorage.length; index += 1) {
    const key = localStorage.key(index);
    if (key && prefixes.some(prefix => key.startsWith(prefix))) keys.push(key);
  }
  keys.forEach(key => localStorage.removeItem(key));
  cacheSize.value = 0;
  modal.value = null;
  notify(`已清除 ${keys.length} 项应用缓存`);
}

function exportSettings() {
  const safeSettings = JSON.parse(JSON.stringify(settings)) as AppSettings;
  const blob = new Blob([JSON.stringify(safeSettings, null, 2)], { type: 'application/json' });
  const link = document.createElement('a');
  link.href = URL.createObjectURL(blob);
  link.download = 'studyflow-settings-v1.json';
  link.click();
  URL.revokeObjectURL(link.href);
  notify('设置文件已导出');
}

function validImportedSettings(value: unknown): value is AppSettings {
  if (!value || typeof value !== 'object') return false;
  const data = value as Partial<AppSettings>;
  const validSections = ['general', 'appearance', 'modelPreferences', 'chat', 'learning', 'notifications'].every(key => {
    const section = data[key as keyof AppSettings];
    return Boolean(section && typeof section === 'object' && !Array.isArray(section));
  });
  return data.version === 1 && validSections;
}

async function importSettings(event: Event) {
  const file = (event.target as HTMLInputElement).files?.[0];
  if (!file) return;
  try {
    const value: unknown = JSON.parse(await file.text());
    if (!validImportedSettings(value)) throw new Error('文件版本或设置结构不匹配');
    const imported = normalizeImportedSettings(value);
    Object.assign(settings, imported);
    store.persistSettings();
    await saveSettingsMock(settings);
    initialBusinessJson.value = businessJson.value;
    modal.value = null;
    notify('设置已导入并应用');
  } catch (error) {
    notify(error instanceof Error ? error.message : '设置文件读取失败');
  } finally {
    if (importInput.value) importInput.value.value = '';
  }
}

async function saveBusinessSettings() {
  try {
    await saveSettingsMock(settings);
    initialBusinessJson.value = businessJson.value;
    businessSaved.value = true;
    notify('已在本次页面会话中保存演示设置');
  } catch {
    notify('设置保存失败');
  }
}

async function confirmReset() {
  store.resetSettings();
  await saveSettingsMock(settings);
  initialBusinessJson.value = businessJson.value;
  modal.value = null;
  notify('已恢复默认设置');
}

function keydown(event: KeyboardEvent) {
  if (event.key === 'Escape') modal.value = null;
}

watch(() => route.query.section, section => {
  if (typeof section === 'string' && categories.some(category => category.id === section)) activeSection.value = section as SectionId;
}, { immediate: true });

watch(() => settings.general.defaultHome, home => localStorage.setItem('studyflow.default-home', home), { immediate: true });

onMounted(() => {
  configuredModels.value = readConfiguredModels();
  initialBusinessJson.value = businessJson.value;
  cacheSize.value = countCache();
  void refreshPermissions();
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
        <header class="settings-content-heading"><div><p>{{ selectedCategory.label }}</p><h2>{{ selectedCategory.label }}</h2></div><span v-if="['models', 'chat', 'learning', 'notifications'].includes(activeSection)" class="business-badge">{{ businessSaved ? '演示设置已保存 · 当前会话' : '后端保存接口待接入' }}</span></header>

        <template v-if="activeSection === 'general'">
          <WeatherPreferences />
          <SettingsSection title="基本偏好" description="设置 StudyFlow 的基础使用方式。">
            <SettingsItem title="界面语言" description="当前仅提供简体中文界面。"><select v-model="settings.general.language" aria-label="界面语言"><option value="zh-CN">简体中文</option><option value="en-US" disabled>English（暂未提供）</option></select></SettingsItem>
            <SettingsItem title="系统时区" description="用于学习记录和任务时间的展示。"><select v-model="settings.general.timezone" aria-label="系统时区"><option value="Asia/Shanghai">中国标准时间（上海）</option><option value="Asia/Hong_Kong">香港</option><option value="Asia/Tokyo">东京</option><option value="UTC">UTC</option></select></SettingsItem>
            <SettingsItem title="默认首页" description="登录后打开的页面。"><select v-model="settings.general.defaultHome" aria-label="默认首页"><option value="/chat">AI 智能对话</option><option value="/dashboard">学习工作台</option></select></SettingsItem>
            <SettingsItem title="恢复上次访问页面" description="登录后返回最近访问的业务页面。"><button class="switch" type="button" role="switch" :aria-checked="settings.general.restoreLastPage" @click="settings.general.restoreLastPage = !settings.general.restoreLastPage"><i></i></button></SettingsItem>
            <SettingsItem title="删除前确认" description="此偏好将在删除操作接入后生效。"><button class="switch" type="button" role="switch" :aria-checked="settings.general.confirmDelete" @click="settings.general.confirmDelete = !settings.general.confirmDelete"><i></i></button></SettingsItem>
          </SettingsSection>
        </template>

        <template v-else-if="activeSection === 'appearance'">
          <SettingsSection title="主题" description="主题会立即作用于整个 StudyFlow 工作区，并保存在本机。">
            <div class="theme-previews"><ThemePreview v-for="mode in (['light', 'dark', 'system'] as ThemeMode[])" :key="mode" :mode="mode" :active="settings.appearance.theme === mode" @select="store.setTheme" /></div>
            <SettingsItem title="强调色" description="应用于导航选中状态和主要操作。"><div class="accent-picker"><button v-for="color in colors" :key="color" type="button" :style="{ '--swatch': color }" :aria-label="`强调色 ${color}`" :aria-pressed="settings.appearance.accentColor === color" :class="{ active: settings.appearance.accentColor === color }" @click="settings.appearance.accentColor = color"></button><input v-model="settings.appearance.accentColor" type="color" aria-label="自定义强调色" /></div></SettingsItem>
            <SettingsItem title="界面字体大小" description="默认 14px，调整导航、标题与控件字号。"><div class="range-setting"><input v-model.number="settings.appearance.fontSize" type="range" min="14" max="20" aria-label="界面字体大小" /><output>{{ settings.appearance.fontSize }} px</output></div></SettingsItem>
            <SettingsItem title="聊天内容字号" description="仅调整消息正文与 Markdown，不改变导航、按钮或输入框。"><select v-model.number="settings.appearance.chatFontSize" aria-label="聊天内容字号"><option :value="14">紧凑 · 14px</option><option :value="16">标准 · 16px</option><option :value="18">舒适 · 18px</option><option :value="20">大字体 · 20px</option></select></SettingsItem>
            <SettingsItem title="紧凑布局" description="减少导航与列表项目之间的间距。"><button class="switch" type="button" role="switch" :aria-checked="settings.appearance.compactLayout" @click="settings.appearance.compactLayout = !settings.appearance.compactLayout"><i></i></button></SettingsItem>
            <SettingsItem title="侧边栏默认展开" description="修改后立即更新主导航显示状态。"><button class="switch" type="button" role="switch" :aria-checked="settings.appearance.sidebarDefaultExpanded" @click="settings.appearance.sidebarDefaultExpanded = !settings.appearance.sidebarDefaultExpanded"><i></i></button></SettingsItem>
            <SettingsItem title="界面动画" description="关闭后将减少转场和加载动画。"><button class="switch" type="button" role="switch" :aria-checked="settings.appearance.animations" @click="settings.appearance.animations = !settings.appearance.animations"><i></i></button></SettingsItem>
          </SettingsSection>
          <button class="subtle-action reset-appearance" type="button" @click="settings.appearance = { ...store.defaultSettings.appearance }">恢复默认外观</button>
        </template>

        <template v-else-if="activeSection === 'models'">
          <SettingsSection title="默认模型" description="模型从模型服务模块读取；当前尚无已配置模型。">
            <SettingsItem v-for="preference in modelPreferences" :key="preference.key" :title="preference.label" description="用于后续对应学习能力。"><div class="model-select-wrap"><select v-model="settings.modelPreferences[preference.key]" :disabled="modelsFor(preference.types).length === 0" :aria-label="preference.label"><option value="">{{ modelsFor(preference.types).length ? '选择模型' : '暂无已配置模型' }}</option><option v-for="model in modelsFor(preference.types)" :key="model.id" :value="model.id">{{ model.name }}</option></select><RouterLink to="/providers" class="inline-link">配置模型 <AppIcon name="external" :size="13" /></RouterLink></div></SettingsItem>
          </SettingsSection>
        </template>

        <template v-else-if="activeSection === 'chat'">
          <SettingsSection title="发送与生成" description="偏好已可编辑；当前聊天回复为演示行为，尚未连接流式 AI API。">
            <SettingsItem title="发送快捷键" description="聊天输入框的快捷键联动待接入。"><select v-model="settings.chat.sendShortcut"><option value="enter">Enter 发送</option><option value="ctrl-enter">Ctrl + Enter 发送</option></select></SettingsItem>
            <SettingsItem title="默认流式输出" description="后端 SSE 接口尚未连接。"><button class="switch" type="button" role="switch" :aria-checked="settings.chat.streaming" @click="settings.chat.streaming = !settings.chat.streaming"><i></i></button><span class="inline-note">待接入</span></SettingsItem>
            <SettingsItem title="自动生成会话标题" description="会话管理模块尚未实现。"><button class="switch" type="button" role="switch" :aria-checked="settings.chat.autoTitle" @click="settings.chat.autoTitle = !settings.chat.autoTitle"><i></i></button><span class="inline-note">待接入</span></SettingsItem>
          </SettingsSection>
          <SettingsSection title="消息显示" description="渲染和使用统计展示选项将在真实聊天模块接入。">
            <SettingsItem title="Markdown 渲染" description="支持代码块、列表等内容的格式化显示。"><button class="switch" type="button" role="switch" :aria-checked="settings.chat.markdown" @click="settings.chat.markdown = !settings.chat.markdown"><i></i></button><span class="inline-note">待接入</span></SettingsItem>
            <SettingsItem title="数学公式渲染" description="KaTeX 尚未安装到当前项目。"><button class="switch" type="button" role="switch" :aria-checked="settings.chat.math" @click="settings.chat.math = !settings.chat.math"><i></i></button><span class="inline-note">待接入</span></SettingsItem>
            <SettingsItem title="代码语法高亮" description="Highlight.js 尚未安装到当前项目。"><button class="switch" type="button" role="switch" :aria-checked="settings.chat.codeHighlight" @click="settings.chat.codeHighlight = !settings.chat.codeHighlight"><i></i></button><span class="inline-note">待接入</span></SettingsItem>
            <SettingsItem title="显示模型名称" description="真实模型调用尚未接入。"><button class="switch" type="button" role="switch" :aria-checked="settings.chat.showModel" @click="settings.chat.showModel = !settings.chat.showModel"><i></i></button><span class="inline-note">待接入</span></SettingsItem>
            <SettingsItem title="显示 Token 用量" description="后端暂未提供 Token 用量数据。"><button class="switch" type="button" role="switch" :aria-checked="settings.chat.showTokens" @click="settings.chat.showTokens = !settings.chat.showTokens"><i></i></button><span class="inline-note">待接入</span></SettingsItem>
            <SettingsItem title="显示响应耗时" description="后端暂未提供响应时间数据。"><button class="switch" type="button" role="switch" :aria-checked="settings.chat.showLatency" @click="settings.chat.showLatency = !settings.chat.showLatency"><i></i></button><span class="inline-note">待接入</span></SettingsItem>
          </SettingsSection>
          <SettingsSection title="默认提示词与参数" description="保存后供后续模型请求使用。">
            <SettingsItem title="系统提示词" description="为未来的聊天会话设置默认指导内容。"><textarea v-model="settings.chat.systemPrompt" rows="3" placeholder="例如：请用清晰、分步骤的方式帮助我学习。" /></SettingsItem>
            <SettingsItem title="Temperature" description="控制回答的随机性。"><div class="range-setting"><input v-model.number="settings.chat.temperature" type="range" min="0" max="2" step="0.1" /><output>{{ settings.chat.temperature.toFixed(1) }}</output></div></SettingsItem>
            <SettingsItem title="Top P" description="设置候选词采样范围。"><div class="range-setting"><input v-model.number="settings.chat.topP" type="range" min="0" max="1" step="0.05" /><output>{{ settings.chat.topP.toFixed(2) }}</output></div></SettingsItem>
            <SettingsItem title="上下文管理策略" description="当前会话没有持久化对话历史。"><select v-model="settings.chat.contextStrategy"><option value="balanced">平衡模式</option><option value="recent">优先最近消息</option><option value="full">保留完整上下文</option></select></SettingsItem>
          </SettingsSection>
        </template>

        <template v-else-if="activeSection === 'learning'">
          <SettingsSection title="学习习惯" description="为后续 AI 提示词和学习计划提供默认偏好。">
            <SettingsItem title="每日学习目标" description="设置每天希望投入的学习时间。"><div class="range-setting"><input v-model.number="settings.learning.dailyGoalMinutes" type="range" min="15" max="360" step="15" /><output>{{ settings.learning.dailyGoalMinutes }} 分钟</output></div></SettingsItem>
            <SettingsItem title="AI 教学方式"><select v-model="settings.learning.teachingStyle"><option value="direct">直接讲解</option><option value="socratic">启发式教学</option><option value="step-by-step">分步讲解</option></select></SettingsItem>
            <SettingsItem title="知识总结详细程度"><select v-model="settings.learning.summaryDetail"><option value="brief">简洁</option><option value="balanced">适中</option><option value="detailed">详细</option></select></SettingsItem>
            <SettingsItem title="默认知识点输出格式"><select v-model="settings.learning.knowledgeFormat"><option value="outline">分层提纲</option><option value="markdown">Markdown</option><option value="qa">问答卡片</option></select></SettingsItem>
            <SettingsItem title="默认复习提醒时间"><input v-model="settings.learning.reviewTime" type="time" /></SettingsItem>
          </SettingsSection>
          <SettingsSection title="学习辅助" description="智能总结功能尚未连接模型服务。">
            <SettingsItem title="自动生成知识点"><button class="switch" type="button" role="switch" :aria-checked="settings.learning.autoKnowledgePoints" @click="settings.learning.autoKnowledgePoints = !settings.learning.autoKnowledgePoints"><i></i></button><span class="inline-note">待模型服务接入</span></SettingsItem>
            <SettingsItem title="自动生成复习建议"><button class="switch" type="button" role="switch" :aria-checked="settings.learning.autoReviewSuggestions" @click="settings.learning.autoReviewSuggestions = !settings.learning.autoReviewSuggestions"><i></i></button><span class="inline-note">待模型服务接入</span></SettingsItem>
            <SettingsItem title="允许个性化学习记忆" description="允许应用在本地记住学习风格偏好。"><button class="switch" type="button" role="switch" :aria-checked="settings.learning.memoryConsent" @click="settings.learning.memoryConsent = !settings.learning.memoryConsent"><i></i></button></SettingsItem>
          </SettingsSection>
        </template>

        <template v-else-if="activeSection === 'notifications'">
          <SettingsSection title="通知渠道" description="以下为会话内演示偏好，尚未同步至通知服务。消息记录始终保留，免打扰仅用于未来的提醒渠道。">
            <SettingsItem title="站内通知"><button class="switch" type="button" role="switch" :aria-checked="settings.notifications.inApp" @click="settings.notifications.inApp = !settings.notifications.inApp"><i></i></button><span class="inline-note">待通知服务接入</span></SettingsItem>
            <SettingsItem title="浏览器通知" :description="`浏览器权限：${notificationPermissionLabel}`"><button v-if="browserPermission !== 'granted'" class="subtle-action" type="button" :disabled="browserPermission === 'denied' || browserPermission === 'unsupported'" @click="requestBrowserNotifications">{{ browserPermission === 'denied' ? '请在浏览器设置中允许' : browserPermission === 'unsupported' ? '当前浏览器不支持' : '请求通知权限' }}</button><button v-else class="switch" type="button" role="switch" :aria-checked="settings.notifications.browser" @click="settings.notifications.browser = !settings.notifications.browser"><i></i></button></SettingsItem>
            <SettingsItem title="QQ Bot 通知" description="QQ Bot 尚未连接。"><button class="switch" type="button" role="switch" :aria-checked="settings.notifications.qqBot" @click="settings.notifications.qqBot = !settings.notifications.qqBot"><i></i></button><RouterLink to="/bot" class="inline-link">查看配置 <AppIcon name="external" :size="13" /></RouterLink><span class="inline-note">未连接</span></SettingsItem>
          </SettingsSection>
          <SettingsSection title="通知事件">
            <SettingsItem title="学习任务提醒"><button class="switch" type="button" role="switch" :aria-checked="settings.notifications.taskReminder" @click="settings.notifications.taskReminder = !settings.notifications.taskReminder"><i></i></button><span class="inline-note">待接入</span></SettingsItem>
            <SettingsItem title="定时任务完成"><button class="switch" type="button" role="switch" :aria-checked="settings.notifications.taskSuccess" @click="settings.notifications.taskSuccess = !settings.notifications.taskSuccess"><i></i></button><span class="inline-note">待接入</span></SettingsItem>
            <SettingsItem title="定时任务失败"><button class="switch" type="button" role="switch" :aria-checked="settings.notifications.taskFailure" @click="settings.notifications.taskFailure = !settings.notifications.taskFailure"><i></i></button><span class="inline-note">待接入</span></SettingsItem>
            <SettingsItem title="知识库构建完成"><button class="switch" type="button" role="switch" :aria-checked="settings.notifications.knowledgeReady" @click="settings.notifications.knowledgeReady = !settings.notifications.knowledgeReady"><i></i></button><span class="inline-note">待接入</span></SettingsItem>
            <SettingsItem title="录音转录和总结完成"><button class="switch" type="button" role="switch" :aria-checked="settings.notifications.recordingReady" @click="settings.notifications.recordingReady = !settings.notifications.recordingReady"><i></i></button><span class="inline-note">待接入</span></SettingsItem>
            <SettingsItem title="OCR 识别完成"><button class="switch" type="button" role="switch" :aria-checked="settings.notifications.ocrReady" @click="settings.notifications.ocrReady = !settings.notifications.ocrReady"><i></i></button><span class="inline-note">待接入</span></SettingsItem>
            <SettingsItem title="模型异常通知"><button class="switch" type="button" role="switch" :aria-checked="settings.notifications.modelError" @click="settings.notifications.modelError = !settings.notifications.modelError"><i></i></button><span class="inline-note">待接入</span></SettingsItem>
            <SettingsItem title="消息提示音"><button class="switch" type="button" role="switch" :aria-checked="settings.notifications.sound" @click="settings.notifications.sound = !settings.notifications.sound"><i></i></button><span class="inline-note">待提醒渠道接入</span></SettingsItem>
          </SettingsSection>
          <SettingsSection title="免打扰时段">
            <SettingsItem title="开启免打扰"><button class="switch" type="button" role="switch" :aria-checked="settings.notifications.doNotDisturb" @click="settings.notifications.doNotDisturb = !settings.notifications.doNotDisturb"><i></i></button><span class="inline-note">待通知服务接入</span></SettingsItem>
            <SettingsItem title="免打扰时间"><div class="time-range"><input v-model="settings.notifications.dndStart" type="time" aria-label="免打扰开始时间" /><span>至</span><input v-model="settings.notifications.dndEnd" type="time" aria-label="免打扰结束时间" /></div></SettingsItem>
          </SettingsSection>
        </template>

        <template v-else-if="activeSection === 'storage'">
          <SettingsSection title="本地缓存" description="仅统计并清理 StudyFlow 业务缓存，不会移除登录凭证和其他应用数据。">
            <SettingsItem title="缓存空间估算" :description="`仅估算 StudyFlow 聊天、知识库、录音、OCR 和笔记缓存，当前 ${formattedCacheSize}。`"><button class="subtle-action danger-action" type="button" @click="modal = 'cache'">清除应用缓存</button></SettingsItem>
            <SettingsItem title="本地界面设置" description="主题、强调色和侧边栏偏好会保存在此浏览器。"><span class="state-label">自动保存</span></SettingsItem>
          </SettingsSection>
          <SettingsSection title="设置文件">
            <SettingsItem title="导出个人设置 JSON" description="只导出设置项，不含 API Key、Token 或 Secret。"><button class="subtle-action" type="button" @click="exportSettings"><AppIcon name="download" :size="14" /> 导出</button></SettingsItem>
            <SettingsItem title="导入个人设置 JSON" description="仅接受版本 1 且包含完整设置分类的文件。"><button class="subtle-action" type="button" @click="modal = 'import'; importInput?.click()"><AppIcon name="upload" :size="14" /> 选择文件</button><input ref="importInput" class="hidden-input" type="file" accept="application/json,.json" @change="importSettings" /></SettingsItem>
            <SettingsItem title="聊天记录导出" description="聊天历史尚未接入持久化。"><button class="subtle-action" type="button" disabled>待聊天模块接入</button></SettingsItem>
            <SettingsItem title="学习笔记导出" description="笔记存储和导出尚未实现。"><button class="subtle-action" type="button" disabled>待笔记模块接入</button></SettingsItem>
          </SettingsSection>
          <SettingsSection title="数据同步"><SettingsItem title="同步状态" description="当前没有连接云端设置同步服务。"><span class="state-label pending-state">尚未同步</span></SettingsItem></SettingsSection>
          <button class="subtle-action danger-action reset-settings" type="button" @click="modal = 'reset'"><AppIcon name="refresh" :size="14" /> 恢复默认设置</button>
        </template>

        <template v-else-if="activeSection === 'privacy'">
          <SettingsSection title="浏览器权限" description="权限状态由当前浏览器提供，不会自动请求摄像头或麦克风。">
            <SettingsItem title="麦克风" description="录音功能调用前仍需浏览器授权。"><span class="permission-pill" :class="permissionColors[microphonePermission]">{{ permissionLabel(microphonePermission) }}</span></SettingsItem>
            <SettingsItem title="摄像头" description="仅在后续拍摄功能中使用。"><span class="permission-pill" :class="permissionColors[cameraPermission]">{{ permissionLabel(cameraPermission) }}</span></SettingsItem>
            <SettingsItem title="浏览器通知"><span class="permission-pill" :class="permissionColors[browserPermission]">{{ permissionLabel(browserPermission) }}</span></SettingsItem>
            <SettingsItem title="个性化学习记忆授权" description="开启后用于未来的学习偏好提示。"><button class="switch" type="button" role="switch" :aria-checked="settings.learning.memoryConsent" @click="settings.learning.memoryConsent = !settings.learning.memoryConsent"><i></i></button></SettingsItem>
          </SettingsSection>
          <SettingsSection title="数据与账户安全">
            <div class="privacy-note"><AppIcon name="info" :size="17" /><p>连接第三方 AI 模型时，你提交的提示词和相关资料可能会发送到所配置的服务商。请避免提交密码、密钥或其他敏感信息。StudyFlow 不会在导出的设置文件中包含凭证。</p></div>
            <SettingsItem title="登录设备管理" description="设备会话列表 API 尚未实现。"><button class="subtle-action" type="button" disabled>待后端接入</button></SettingsItem>
            <SettingsItem title="修改密码" description="密码修改 API 尚未实现。"><button class="subtle-action" type="button" disabled>待后端接入</button></SettingsItem>
            <SettingsItem title="隐私说明"><a class="inline-link" href="/privacy" @click.prevent="notify('隐私说明页面尚未发布')">查看隐私说明</a></SettingsItem>
          </SettingsSection>
        </template>

        <template v-else-if="activeSection === 'about'">
          <SettingsSection title="StudyFlow 学流">
            <div class="about-brand"><span class="about-logo">S</span><div><strong>StudyFlow 学流</strong><p>面向大学生的 AI 学习生产力平台。</p></div></div>
            <SettingsItem title="项目版本"><span class="version-value">v{{ packageInfo.version }}</span></SettingsItem>
            <SettingsItem title="技术栈"><span class="tech-stack">Vue 3 · TypeScript · Vite · Vue Router · Pinia</span></SettingsItem>
            <SettingsItem title="开源依赖许可" description="依赖库各自的许可证信息可在项目 package-lock.json 中查看。"><a class="inline-link" href="/licenses" @click.prevent="notify('许可证清单页面尚未生成')">查看依赖清单 <AppIcon name="external" :size="13" /></a></SettingsItem>
            <SettingsItem title="项目更新日志"><span class="inline-note">尚未配置更新日志来源</span></SettingsItem>
          </SettingsSection>
        </template>

        <footer v-if="['models', 'chat', 'learning', 'notifications'].includes(activeSection)" class="settings-save-bar"><span>{{ hasUnsavedBusinessSettings ? '有未保存的演示设置' : '业务设置仅保存在当前页面会话' }}</span><button class="save-button" type="button" :disabled="!hasUnsavedBusinessSettings" @click="saveBusinessSettings">保存设置</button></footer>
      </main>
    </div>

    <div v-if="modal" class="settings-modal-backdrop" @click.self="modal = null">
      <section class="settings-modal" role="dialog" aria-modal="true" :aria-labelledby="'confirm-title'">
        <div class="modal-icon" :class="{ danger: modal !== 'import' }"><AppIcon :name="modal === 'cache' ? 'trash' : modal === 'reset' ? 'refresh' : 'upload'" :size="19" /></div>
        <h3 id="confirm-title">{{ modal === 'cache' ? '清除 StudyFlow 应用缓存？' : modal === 'reset' ? '恢复全部默认设置？' : '导入设置文件' }}</h3>
        <p>{{ modal === 'cache' ? `将移除指定的 StudyFlow 业务缓存（约 ${formattedCacheSize}），不会清除登录状态、设置文件或浏览器中的其他数据。` : modal === 'reset' ? '外观、模型偏好、对话、学习和通知设置将恢复默认值。该操作无法自动撤销。' : '导入会覆盖当前设置，应用前会校验文件版本与结构。' }}</p>
        <div class="modal-actions"><button class="subtle-action" type="button" @click="modal = null">取消</button><button v-if="modal !== 'import'" class="save-button" :class="{ 'confirm-danger': modal === 'cache' }" type="button" @click="modal === 'cache' ? clearAppCache() : void confirmReset()">确认</button></div>
      </section>
    </div>
    <Transition name="settings-toast"><div v-if="toast" class="settings-toast" role="status">{{ toast }}</div></Transition>
  </div>
</template>
