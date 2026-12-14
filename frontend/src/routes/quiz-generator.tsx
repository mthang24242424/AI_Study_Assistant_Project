import { createFileRoute } from "@tanstack/react-router";
import { QuizGeneratorPage } from "@/components/pages/QuizGeneratorPage";
export const Route = createFileRoute("/quiz-generator")({ component: QuizGeneratorPage });
