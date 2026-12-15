import { createFileRoute } from "@tanstack/react-router";
import { ResultPage } from "@/components/pages/ExamPages";
export const Route = createFileRoute("/result")({ component: ResultPage });
