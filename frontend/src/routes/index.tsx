import { createFileRoute } from "@tanstack/react-router";
import { Sidebar } from "@/components/dashboard/Sidebar";
import { AppHeader } from "@/components/layout/AppHeader";
import {
  Achievements, Activity, ContinueLearning, ProfileCalendar, Progress, QuickStats, TodayPlan,
} from "@/components/dashboard/Widgets";

export const Route = createFileRoute("/")({
  head: () => ({
    meta: [
      { title: "Overview — LumiLearn" },
      { name: "description", content: "Your learning activity, progress, courses and today's plan." },
      { property: "og:title", content: "Overview — LumiLearn" },
      { property: "og:description", content: "Your learning activity, progress, courses and today's plan." },
      { property: "og:type", content: "website" },
      { name: "twitter:card", content: "summary_large_image" },
    ],
  }),
  component: Index,
});

function Index() {
  return (
    <div className="flex min-h-screen gap-5 bg-background p-5 font-sans">
      <Sidebar />
      <main className="min-w-0 flex-1 space-y-5">
        <AppHeader />
        <div className="grid items-stretch gap-5 md:grid-cols-[minmax(0,1fr)_240px] xl:grid-cols-[minmax(0,1fr)_280px]">
          <div className="grid min-w-0 gap-5 sm:grid-cols-[minmax(0,1.15fr)_minmax(0,1fr)]">
            <Activity />
            <Progress />
          </div>
          <ProfileCalendar />
          <ContinueLearning />
          <TodayPlan />
          <QuickStats />
          <Achievements />
        </div>
      </main>
    </div>
  );
}
