import { createFileRoute } from "@tanstack/react-router";
import { SettingsPage } from "@/components/pages/SettingsAuthPages";
export const Route = createFileRoute("/settings")({ component: SettingsPage });
