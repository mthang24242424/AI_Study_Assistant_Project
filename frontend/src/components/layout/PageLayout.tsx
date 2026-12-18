import type { ReactNode } from "react";
import { Sidebar } from "@/components/dashboard/Sidebar";
import { AppHeader } from "@/components/layout/AppHeader";

export function PageLayout({ title, description, action, children }: { title: string; description: string; action?: ReactNode; children: ReactNode }) {
  return (
    <div className="flex min-h-screen gap-5 bg-background p-3 font-sans sm:p-5">
      <div className="sticky top-3 hidden h-[calc(100vh-1.5rem)] shrink-0 sm:top-5 sm:h-[calc(100vh-2.5rem)] md:block">
        <Sidebar />
      </div>
      <main className="min-w-0 flex-1 space-y-5 pb-24 md:pb-5">
        <AppHeader />
        <section className="flex flex-wrap items-end justify-between gap-4 px-1 py-1"><div><p className="mb-1 text-xs font-medium uppercase tracking-[0.16em] text-primary">LumiLearn</p><h1 className="text-2xl font-semibold tracking-tight text-ink sm:text-3xl">{title}</h1><p className="mt-1 text-sm text-muted-foreground">{description}</p></div>{action ? <div className="flex shrink-0 items-center gap-2">{action}</div> : null}</section>
        <div className="space-y-5">{children}</div>
      </main>
    </div>
  );
}

export function PrimaryLink({ href, children }: { href: string; children: ReactNode }) {
  return <a href={href} className="inline-flex items-center justify-center gap-2 rounded-xl bg-primary px-4 py-2.5 text-sm font-semibold text-primary-foreground shadow-sm transition hover:opacity-90">{children}</a>;
}
export function SecondaryLink({ href, children }: { href: string; children: ReactNode }) {
  return <a href={href} className="inline-flex items-center justify-center gap-2 rounded-xl border border-border bg-card px-4 py-2.5 text-sm font-medium text-ink transition hover:bg-muted">{children}</a>;
}
export function SectionCard({ children, className = "", id }: { children: ReactNode; className?: string; id?: string }) {
  return <section id={id} className={`min-w-0 rounded-3xl bg-card p-5 shadow-sm ${className}`}>{children}</section>;
}
export function PageTitle({ children, detail }: { children: ReactNode; detail?: ReactNode }) {
  return <div className="mb-4 flex flex-wrap items-center justify-between gap-3"><h2 className="font-semibold text-ink">{children}</h2>{detail}</div>;
}
export function StatCard({ label, value, note, icon: Icon, tone = "primary" }: { label: string; value: string; note: string; icon: typeof Bell; tone?: "primary" | "success" | "warning" | "info" }) {
  const tones = { primary: "bg-accent text-primary", success: "bg-success-soft text-success", warning: "bg-warning-soft text-warning", info: "bg-info-soft text-info" };
  return <SectionCard className="flex items-center gap-4 p-4 sm:p-5"><span className={`grid size-11 shrink-0 place-items-center rounded-2xl ${tones[tone]}`}><Icon className="size-5" /></span><div className="min-w-0"><p className="text-xs text-muted-foreground">{label}</p><p className="mt-0.5 text-2xl font-semibold text-ink">{value}</p><p className="mt-0.5 truncate text-[11px] text-muted-foreground">{note}</p></div></SectionCard>;
}


