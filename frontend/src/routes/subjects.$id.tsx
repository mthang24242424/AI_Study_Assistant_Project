import { createFileRoute } from "@tanstack/react-router";
import { SubjectDocumentsPage } from "@/components/pages/SubjectDocumentsPage";

export const Route = createFileRoute("/subjects/$id")({
  component: SubjectDocumentsRoute,
});

function SubjectDocumentsRoute() {
  const { id } = Route.useParams();
  return <SubjectDocumentsPage subjectId={id} />;
}
