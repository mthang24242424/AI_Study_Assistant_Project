import { createFileRoute } from "@tanstack/react-router";
import { AttemptHistoryPage } from "@/components/pages/AttemptHistoryPage";

export const Route = createFileRoute("/attempts/")({
  component: AttemptHistoryPage,
});
