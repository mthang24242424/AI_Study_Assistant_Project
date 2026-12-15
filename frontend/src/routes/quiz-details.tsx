import { createFileRoute } from "@tanstack/react-router";
import { QuizDetailPage } from "@/components/pages/QuizPages";
export const Route = createFileRoute("/quiz-details")({ component: QuizDetailPage });
