import { createFileRoute, redirect } from "@tanstack/react-router";

export const Route = createFileRoute("/subject-details")({
  beforeLoad: () => {
    throw redirect({ to: "/subjects" });
  },
});
