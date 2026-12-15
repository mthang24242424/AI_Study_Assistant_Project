import { createFileRoute } from "@tanstack/react-router";
import { AnalyticsDashboardPage } from "@/components/pages/AnalyticsDashboardPage";

export const Route = createFileRoute("/dashboard")({
  component: AnalyticsDashboardPage,
});
