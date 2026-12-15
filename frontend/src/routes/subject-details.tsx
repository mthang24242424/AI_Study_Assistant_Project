import { createFileRoute } from "@tanstack/react-router";
import { SubjectDetailPage } from "@/components/pages/SubjectPages";
export const Route = createFileRoute("/subject-details")({ component: SubjectDetailPage });
