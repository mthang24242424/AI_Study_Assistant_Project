import { createFileRoute } from "@tanstack/react-router";
import { ExamTakingPage } from "@/components/pages/ExamTakingPage";

export const Route = createFileRoute("/exam/$attemptId")({
  component: AttemptExamRoute,
});

function AttemptExamRoute() {
  const { attemptId } = Route.useParams();
  return <ExamTakingPage attemptId={attemptId} />;
}
