import { createFileRoute } from "@tanstack/react-router";
import { QuizGeneratorPage } from "@/components/pages/QuizGeneratorPage";

interface QuizGeneratorSearch {
  subjectId?: string;
  documentId?: string;
}

export const Route = createFileRoute("/quiz-generator")({
  validateSearch: (search: Record<string, unknown>): QuizGeneratorSearch => ({
    ...(typeof search["subjectId"] === "string" && search["subjectId"]
      ? { subjectId: search["subjectId"] }
      : {}),
    ...(typeof search["documentId"] === "string" && search["documentId"]
      ? { documentId: search["documentId"] }
      : {}),
  }),
  component: QuizGeneratorRoute,
});

function QuizGeneratorRoute() {
  const { subjectId, documentId } = Route.useSearch();
  return (
    <QuizGeneratorPage
      initialSubjectId={subjectId}
      initialDocumentId={documentId}
    />
  );
}
