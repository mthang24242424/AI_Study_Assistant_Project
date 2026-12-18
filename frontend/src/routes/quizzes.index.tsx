import { createFileRoute } from "@tanstack/react-router";
import { QuizLibraryPage } from "@/components/pages/QuizLibraryPage";

export const Route = createFileRoute("/quizzes/")({
  component: QuizLibraryPage,
});
