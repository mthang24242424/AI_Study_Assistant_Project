import { createFileRoute } from "@tanstack/react-router";
import { SubjectsPage } from "@/components/pages/SubjectPages";
export const Route = createFileRoute("/subjects")({ component: SubjectsPage });
