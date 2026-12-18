import { createFileRoute } from "@tanstack/react-router";
import { SubjectsPage } from "@/components/pages/SubjectPages";

export const Route = createFileRoute("/subjects/")({
  validateSearch: (search: Record<string, unknown>): { search?: string } =>
    typeof search["search"] === "string" && search["search"]
      ? { search: search["search"] }
      : {},
  component: SubjectsRoute,
});

function SubjectsRoute() {
  const { search } = Route.useSearch();
  return <SubjectsPage initialSearch={search} />;
}
