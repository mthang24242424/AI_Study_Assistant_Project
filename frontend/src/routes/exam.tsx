import { createFileRoute } from "@tanstack/react-router";
import { ExamPage } from "@/components/pages/ExamPages";
export const Route = createFileRoute("/exam")({ component: ExamPage });
