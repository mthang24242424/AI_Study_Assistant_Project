import { createFileRoute } from "@tanstack/react-router";
import { AttemptResultPage } from "@/components/pages/AttemptResultPage";

export const Route = createFileRoute("/attempts/$id/result")({
  component: AttemptResultRoute,
});

function AttemptResultRoute() {
  const { id } = Route.useParams();
  return <AttemptResultPage attemptId={id} />;
}
