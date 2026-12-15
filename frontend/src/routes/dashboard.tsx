import { createFileRoute } from "@tanstack/react-router";
import { DashboardHomePage } from "@/components/pages/DashboardHomePage";

export const Route = createFileRoute("/dashboard")({
  component: DashboardHomePage,
});
