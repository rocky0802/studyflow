<script setup lang="ts">
import { onMounted, watch } from 'vue';
import AppIcon from '@/shared/components/AppIcon.vue';
import ProfileTagSelector from './ProfileTagSelector.vue';
import ProfileNotice from './ProfileNotice.vue';
import { useLearningProfile } from '../composables/useLearningProfile';
import { useProfileUi } from '../composables/useProfileUi';
import { profileDemoMode } from '../api/profile.api';
const emit = defineEmits<{ dirty: [value: boolean]; busy: [value: boolean] }>(); const ui = useProfileUi();
const { form, dirty, loading, ready, saving, error, load, save, reset } = useLearningProfile();
watch(dirty, v => emit('dirty', v), { immediate: true }); watch(saving, v => emit('busy', v)); onMounted(load);
const directions = ['Java 后端开发', 'Python', '人工智能', '深度学习', '数据结构与算法', '数据库', '英语学习', '科研论文'];
const goals = ['课程学习', '考试复习', '求职准备', '技能提升', '科研学习', '语言学习'];
const styles = ['理论讲解', '实际案例', '代码实践', '题目训练', '知识点总结', '循序渐进式辅导'];
const preferences = [{ key: 'practicalExamples', title: '优先使用实际案例', description: '将抽象知识和真实场景联系起来。' }, { key: 'codeExamples', title: '提供代码示例', description: '在适用的讲解中加入可理解的代码。' }, { key: 'reviewQuestions', title: '回答后生成复习题', description: '用小练习检验自己的理解。' }, { key: 'adaptiveDifficulty', title: '根据知识水平调整难度', description: '从你已掌握的知识开始解释。' }] as const;
async function submit() { if (await save()) ui.notify(profileDemoMode ? '学习档案已保存到当前预览，尚未同步至服务器' : '学习档案及授权偏好已更新'); }
async function cancel() { if (await ui.confirm({ title: '放弃档案修改？', message: '本次尚未保存的学习档案与授权偏好将被还原。', confirmText: '放弃修改' })) reset(); }
</script>
<template><form class="pf-stack pf-learning-form" :aria-busy="saving || loading" @submit.prevent="submit"><div class="pf-notice"><AppIcon name="info" :size="17" /><span>所有字段均为选填。只分享你愿意分享的信息，个性化辅导始终由你掌控。</span></div><ProfileNotice :loading="loading" :error="error" @retry="load" /><fieldset class="pf-fieldset pf-stack" :disabled="saving || loading || !ready">
  <section class="pf-card"><header class="pf-section-header"><div><h3>教育背景</h3><p>提供一些学习背景，帮助建立适合你的学习起点。</p></div><span class="pf-badge">选填</span></header><div class="pf-section-body pf-form-grid"><label for="pf-school">学校名称<input id="pf-school" v-model="form.school" placeholder="填写学校名称" maxlength="100" autocomplete="organization" /></label><label for="pf-education">学历层次<select id="pf-education" v-model="form.educationLevel"><option value="">请选择学历层次</option><option v-for="v in ['高中及以下', '专科', '本科', '硕士研究生', '博士研究生', '其他']" :key="v">{{ v }}</option></select></label><label for="pf-major">专业名称<input id="pf-major" v-model="form.major" maxlength="100" placeholder="填写专业名称" /></label><label for="pf-grade">当前年级<input id="pf-grade" v-model="form.grade" maxlength="30" placeholder="例如：大二" /></label></div></section>
  <section class="pf-card"><header class="pf-section-header"><div><h3>学习方向与目标</h3><p>记录你感兴趣的领域，以及想要抵达的地方。</p></div><AppIcon name="book" :size="20" /></header><div class="pf-section-body pf-stacked-form"><div><div class="pf-field-label">学习方向</div><ProfileTagSelector v-model="form.learningDirections" :options="directions" label="学习方向" custom /></div><div><div class="pf-field-label">学习目标</div><ProfileTagSelector v-model="form.learningGoals" :options="goals" label="学习目标" custom /></div><label for="pf-learning-description">详细目标<textarea id="pf-learning-description" v-model="form.goalDescription" rows="3" maxlength="1000" placeholder="例如：希望在本学期掌握数据结构，能够独立完成常见算法题。" /><small class="pf-help">{{ form.goalDescription.length }} / 1000</small></label></div></section>
  <section class="pf-card"><header class="pf-section-header"><div><h3>学习习惯</h3><p>找到自己的节奏，让坚持更轻松。</p></div></header><div class="pf-section-body pf-stacked-form"><div class="pf-form-grid"><label for="pf-daily-target">每日学习目标（分钟）<input id="pf-daily-target" :value="form.dailyTargetMinutes ?? ''" type="number" min="5" max="600" step="5" placeholder="例如：60" @input="form.dailyTargetMinutes = ($event.target as HTMLInputElement).value === '' ? null : Number(($event.target as HTMLInputElement).value)" /></label><label for="pf-level">当前知识掌握水平<select id="pf-level" v-model="form.knowledgeLevel"><option value="">请选择知识水平</option><option v-for="v in ['零基础', '初步了解', '有一定基础', '熟练掌握', '深入研究']" :key="v">{{ v }}</option></select></label></div><div><div class="pf-field-label">偏好的学习时间段</div><ProfileTagSelector v-model="form.preferredStudyPeriods" :options="['清晨', '上午', '下午', '晚间', '时间灵活']" label="学习时间段" /></div><div><div class="pf-field-label">偏好的学习方式</div><ProfileTagSelector v-model="form.learningStyles" :options="styles" label="学习方式" /></div></div></section>
  <section class="pf-card"><header class="pf-section-header"><div><h3>AI 辅导偏好</h3><p>用你喜欢的方式，理解每一个知识点。</p></div><AppIcon name="brain" :size="20" /></header><div class="pf-section-body"><label class="pf-inline-select" for="pf-answer-detail"><span>回答详细程度</span><select id="pf-answer-detail" v-model="form.answerDetail"><option value="concise">简洁直观</option><option value="balanced">适中清晰</option><option value="detailed">详细深入</option></select></label></div><label v-for="item in preferences" :key="item.key" class="pf-setting-row pf-toggle-row"><span class="pf-setting-copy"><strong>{{ item.title }}</strong><span>{{ item.description }}</span></span><input v-model="form[item.key]" class="pf-switch" type="checkbox" role="switch" /></label>
    <label class="pf-consent-row"><span class="pf-setting-icon"><AppIcon name="lock" /></span>
      <span class="pf-setting-copy">
        <strong>允许 AI 使用学习档案进行个性化辅导</strong>
        <span>开启并保存后，智能对话可能将学历、专业、年级、学习方向、目标及详细描述、知识水平、学习时长、时段和辅导偏好发送给当前模型服务商。不发送学校、账号邮箱或第三方身份字段。请勿在档案中填写密码或密钥。</span>
        <span>关闭并保存后，新请求不再附带档案。已发送的信息无法撤回，历史对话中的个人信息也不会自动清除。</span>
      </span>
      <input v-model="form.personalizationEnabled" class="pf-switch" type="checkbox" role="switch" />
    </label>
  </section></fieldset>
  <div class="pf-form-footer pf-card"><span>{{ dirty ? '你有尚未保存的修改' : '你的学习偏好，由你定义' }}</span><div class="pf-button-row"><button class="pf-button" type="button" :disabled="!dirty || saving || loading || !ready" @click="cancel">取消修改</button><button class="pf-button pf-primary" type="submit" :disabled="!dirty || saving || loading || !ready"><AppIcon name="check" :size="16" />{{ saving ? '保存中…' : '保存学习档案' }}</button></div></div>
</form></template>
