import { createFileRoute, redirect } from "@tanstack/react-router";

export const Route = createFileRoute("/quiz-details")({
  beforeLoad: () => {
    throw redirect({ to: "/quizzes" });
  },
});
