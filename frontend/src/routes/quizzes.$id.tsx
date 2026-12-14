import { createFileRoute } from "@tanstack/react-router";
import { QuizDetailPage } from "@/components/pages/QuizDetailPage";

export const Route = createFileRoute("/quizzes/$id")({ component: QuizDetailsRoute });

function QuizDetailsRoute() {
  const { id } = Route.useParams();
  return <QuizDetailPage quizId={id} />;
}
