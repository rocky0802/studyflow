import { computed, reactive, ref, toRaw } from 'vue';
import { defineStore } from 'pinia';
import { profileApi, profileDemoMode } from '../api/profile.api';
import { emptyLearningProfile } from '../mocks/profile.mock';
import type { LearningProfile } from '../types/profile.types';
import { errorText } from './useProfileUi';

export const useLearningProfileStore = defineStore('studyflow-learning-profile', () => {
  const profile = ref<LearningProfile>(emptyLearningProfile());
  const loaded = ref(false); const generation = ref(0);
  // Explicit opt-in and an allowlist: no school, email, user ID or account bindings.
  // API mode uses server authorization as well. Callers must send only what a task needs.
  const tutoringContext = computed(() => !profileDemoMode && profile.value.personalizationEnabled ? {
    learningDirections: profile.value.learningDirections, learningGoals: profile.value.learningGoals,
    knowledgeLevel: profile.value.knowledgeLevel, learningStyles: profile.value.learningStyles,
    answerDetail: profile.value.answerDetail, practicalExamples: profile.value.practicalExamples,
    codeExamples: profile.value.codeExamples, reviewQuestions: profile.value.reviewQuestions,
    adaptiveDifficulty: profile.value.adaptiveDifficulty
  } : null);
  function reset() { generation.value++; profile.value = emptyLearningProfile(); loaded.value = false; }
  return { profile, loaded, generation, tutoringContext, reset };
});

export function useLearningProfile() {
  const store = useLearningProfileStore(); const form = reactive<LearningProfile>(structuredClone(toRaw(store.profile)));
  const baseline = ref(JSON.stringify(form)); const loading = ref(false); const saving = ref(false); const error = ref('');
  const dirty = computed(() => JSON.stringify(form) !== baseline.value);
  const ready = computed(() => store.loaded);
  function reset() { Object.assign(form, structuredClone(toRaw(store.profile))); baseline.value = JSON.stringify(form); error.value = ''; }
  async function load() {
    if (store.loaded) return;
    loading.value = true; error.value = ''; const generation = store.generation;
    try {
      const remote = profileDemoMode ? store.profile : await profileApi.learning();
      const defaults = emptyLearningProfile();
      const result: LearningProfile = {
        ...defaults,
        ...remote,
        school: remote.school ?? '',
        educationLevel: remote.educationLevel ?? '',
        major: remote.major ?? '',
        grade: remote.grade ?? '',
        learningDirections: Array.isArray(remote.learningDirections) ? remote.learningDirections.filter(Boolean) : [],
        learningGoals: Array.isArray(remote.learningGoals) ? remote.learningGoals.filter(Boolean) : [],
        goalDescription: remote.goalDescription ?? '',
        knowledgeLevel: remote.knowledgeLevel ?? '',
        learningStyles: Array.isArray(remote.learningStyles) ? remote.learningStyles.filter(Boolean) : [],
        preferredStudyPeriods: Array.isArray(remote.preferredStudyPeriods) ? remote.preferredStudyPeriods.filter(Boolean) : [],
        answerDetail: remote.answerDetail ?? 'balanced'
      };
      if (generation !== store.generation) return;
      store.profile = result; store.loaded = true; reset();
    }
    catch (e) { error.value = errorText(e); } finally { loading.value = false; }
  }
  async function save() {
    if (saving.value || !store.loaded) return false;
    if (form.dailyTargetMinutes != null && (!Number.isInteger(form.dailyTargetMinutes) || form.dailyTargetMinutes < 5 || form.dailyTargetMinutes > 1440)) { error.value = '每日学习目标应为 5～1440 的整数分钟。'; return false; }
    saving.value = true; error.value = ''; const generation = store.generation;
    try { const value = structuredClone(toRaw(form)); const result = profileDemoMode ? value : await profileApi.saveLearning(value); if (generation !== store.generation) return false; store.profile = result; reset(); return true; }
    catch (e) { error.value = errorText(e); return false; } finally { saving.value = false; }
  }
  return { form, dirty, loading, ready, saving, error, load, save, reset };
}
