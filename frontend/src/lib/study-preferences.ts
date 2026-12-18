import type { QuizDifficulty } from "@/types/quiz-generation";

export interface StudyPreferences {
  weeklyGoalHours: number;
  defaultQuestionCount: 5 | 10 | 15;
  defaultDifficulty: QuizDifficulty;
  studyReminders: boolean;
  weeklySummary: boolean;
  quizSuggestions: boolean;
}

const STORAGE_KEY = "lumilearn:study-preferences";

export const DEFAULT_STUDY_PREFERENCES: StudyPreferences = {
  weeklyGoalHours: 10,
  defaultQuestionCount: 5,
  defaultDifficulty: "MEDIUM",
  studyReminders: true,
  weeklySummary: true,
  quizSuggestions: true,
};

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null;
}

export function loadStudyPreferences(): StudyPreferences {
  if (typeof window === "undefined") return DEFAULT_STUDY_PREFERENCES;
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY);
    if (!raw) return DEFAULT_STUDY_PREFERENCES;
    const parsed: unknown = JSON.parse(raw);
    if (!isRecord(parsed)) return DEFAULT_STUDY_PREFERENCES;
    const weekly = parsed["weeklyGoalHours"];
    const count = parsed["defaultQuestionCount"];
    const diff = parsed["defaultDifficulty"];
    const reminders = parsed["studyReminders"];
    const summary = parsed["weeklySummary"];
    const suggestions = parsed["quizSuggestions"];
    return {
      weeklyGoalHours:
        typeof weekly === "number" && weekly > 0
          ? weekly
          : DEFAULT_STUDY_PREFERENCES.weeklyGoalHours,
      defaultQuestionCount:
        count === 5 || count === 10 || count === 15
          ? count
          : DEFAULT_STUDY_PREFERENCES.defaultQuestionCount,
      defaultDifficulty:
        diff === "EASY" || diff === "MEDIUM" || diff === "HARD"
          ? diff
          : DEFAULT_STUDY_PREFERENCES.defaultDifficulty,
      studyReminders:
        typeof reminders === "boolean"
          ? reminders
          : DEFAULT_STUDY_PREFERENCES.studyReminders,
      weeklySummary:
        typeof summary === "boolean"
          ? summary
          : DEFAULT_STUDY_PREFERENCES.weeklySummary,
      quizSuggestions:
        typeof suggestions === "boolean"
          ? suggestions
          : DEFAULT_STUDY_PREFERENCES.quizSuggestions,
    };
  } catch {
    return DEFAULT_STUDY_PREFERENCES;
  }
}

export function saveStudyPreferences(preferences: StudyPreferences): void {
  if (typeof window === "undefined") return;
  try {
    window.localStorage.setItem(STORAGE_KEY, JSON.stringify(preferences));
  } catch {
    // Ignore storage quota or private browsing errors.
  }
}
