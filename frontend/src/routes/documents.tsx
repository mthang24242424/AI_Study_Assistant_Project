import { createFileRoute } from "@tanstack/react-router";
import { DocumentsPage } from "@/components/pages/DocumentsPage";
export const Route = createFileRoute("/documents")({ component: DocumentsPage });
