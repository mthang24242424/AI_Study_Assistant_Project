import { useCallback, useEffect, useState } from "react";
import { Activity, Achievements, ContinueLearning, ProfileCalendar, Progress, QuickStats, TodayPlan } from "@/components/dashboard/Widgets";
import { AppHeader } from "@/components/layout/AppHeader";
import { Sidebar } from "@/components/dashboard/Sidebar";
import { useAuth } from "@/hooks/use-auth";
import { fetchAnalyticsOverview, type AnalyticsOverview } from "@/lib/analytics-api";
import { fetchAttemptHistory, type AttemptHistoryItem } from "@/lib/attempt-api";
import { extractApiError } from "@/lib/api-client";
import { fetchSubjectQuizzes } from "@/lib/quiz-api";
import { fetchSubjects } from "@/lib/subject-api";
import type { QuizSummary } from "@/types/quiz";

interface DashboardData {
  overview: AnalyticsOverview;
  quizzes: QuizSummary[];
  attempts: AttemptHistoryItem[];
}

export function DashboardHomePage() {
  const { isAuthenticated, isLoading } = useAuth();
  const [data, setData] = useState<DashboardData | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  const loadDashboard = useCallback(async () => {
    if (isLoading || !isAuthenticated) return;
    setLoading(true);
    setError("");
    try {
      const [overview, subjects, history] = await Promise.all([
        fetchAnalyticsOverview(),
        fetchSubjects(),
        fetchAttemptHistory({ page: 0, size: 100 }),
      ]);
      const quizPages = await Promise.all(
        subjects.map((subject) => fetchSubjectQuizzes(subject.id, 0, 100)),
      );
      setData({ overview, quizzes: quizPages.flatMap((page) => page.content), attempts: history.content });
    } catch (cause) {
      setError(extractApiError(cause).message);
    } finally {
      setLoading(false);
    }
  }, [isAuthenticated, isLoading]);

  useEffect(() => {
    if (!isLoading && isAuthenticated) {
      void loadDashboard();
    }
  }, [isAuthenticated, isLoading, loadDashboard]);

  return (
    <div className="flex min-h-screen gap-5 bg-background p-3 font-sans sm:p-5">
      <div className="sticky top-3 hidden h-[calc(100vh-1.5rem)] shrink-0 sm:top-5 sm:h-[calc(100vh-2.5rem)] md:block">
        <Sidebar />
      </div>
      <main className="min-w-0 flex-1 space-y-5 pb-24 md:pb-5">
        <AppHeader />
        {error && (
          <div
            role="alert"
            className="flex flex-wrap items-center justify-between gap-3 rounded-2xl border border-destructive/20 bg-card p-5 text-sm text-destructive"
          >
            <span>{error}</span>
            <button
              type="button"
              onClick={() => void loadDashboard()}
              className="rounded-xl border px-4 py-2 font-medium hover:bg-muted"
            >
              Thử lại
            </button>
          </div>
        )}
        <div className="grid min-w-0 gap-5 xl:grid-cols-[minmax(0,1.18fr)_minmax(0,1.05fr)_minmax(280px,.72fr)]">
          <Activity attempts={data?.attempts ?? []} loading={loading} />
          <Progress quizzes={data?.quizzes ?? []} attempts={data?.attempts ?? []} loading={loading} />
          <div id="schedule" className="scroll-mt-5">
            <ProfileCalendar attempts={data?.attempts ?? []} />
          </div>
        </div>
        <div className="grid min-w-0 gap-5 xl:grid-cols-[minmax(0,2.23fr)_minmax(280px,.72fr)]">
          <ContinueLearning quizzes={data?.quizzes ?? []} attempts={data?.attempts ?? []} loading={loading} />
          <TodayPlan quizzes={data?.quizzes ?? []} attempts={data?.attempts ?? []} loading={loading} />
        </div>
        <div className="grid min-w-0 gap-5 xl:grid-cols-[minmax(0,2.23fr)_minmax(280px,.72fr)]">
          <QuickStats overview={data?.overview ?? null} loading={loading} />
          <Achievements overview={data?.overview ?? null} loading={loading} />
        </div>
      </main>
    </div>
  );
}
