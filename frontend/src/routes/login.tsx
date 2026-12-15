import { createFileRoute } from "@tanstack/react-router";
import { LoginPage } from "@/components/pages/SettingsAuthPages";
export const Route = createFileRoute("/login")({ component: LoginPage });
