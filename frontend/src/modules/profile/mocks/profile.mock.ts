import type { LearningProfile, UserProfile } from '../types/profile.types';
export const emptyLearningProfile = (): LearningProfile => ({ school: '', educationLevel: '', major: '', grade: '', learningDirections: [], learningGoals: [], goalDescription: '', dailyTargetMinutes: null, preferredStudyPeriods: [], knowledgeLevel: '', learningStyles: [], personalizationEnabled: false, answerDetail: 'balanced', practicalExamples: false, codeExamples: false, reviewQuestions: false, adaptiveDifficulty: false });

/** Per authenticated store instance; no fictional achievements, credentials or bindings. */
export function createProfilePreview() {
  let learning = emptyLearningProfile();
  return {
    saveProfile: async (current: UserProfile, changes: Pick<UserProfile, 'username' | 'bio'>): Promise<UserProfile> => ({ ...current, ...changes }),
    getLearning: async () => structuredClone(learning),
    saveLearning: async (value: LearningProfile) => { learning = structuredClone(value); return structuredClone(learning); }
  };
}
