import { LayoutGrid, BookOpen, FileText, LibraryBig, Sparkles, ChartNoAxesColumnIncreasing, Settings, Crown, Play, Laptop, CalendarDays } from "lucide-react";
import { Link, useRouterState } from "@tanstack/react-router";

const items = [
  { label: "Overview", to: "/", icon: LayoutGrid },
  { label: "Subjects", to: "/subjects", icon: BookOpen },
  { label: "Documents", to: "/documents", icon: FileText },
  { label: "Quiz Sets", to: "/quizzes", icon: LibraryBig },
  { label: "Schedule", to: "/dashboard", icon: CalendarDays },
  { label: "AI Generator", to: "/quiz-generator", icon: Sparkles },
  { label: "Analytics", to: "/analytics", icon: ChartNoAxesColumnIncreasing },
  { label: "Settings", to: "/settings", icon: Settings },
] as const;
const mobileItems = items;

export function Sidebar() {
  const location = useRouterState({ select: (state) => ({ pathname: state.location.pathname, hash: state.location.hash }) });
  const isActive = (to: string, label: string) => {
    if (label === "Schedule") return location.pathname === "/dashboard" && location.hash === "schedule";
    if (label === "Overview") return location.pathname === "/" || (location.pathname === "/dashboard" && location.hash !== "schedule");
    return location.pathname === to || location.pathname.startsWith(`${to}/`);
  };
  return (
    <>
      <aside className="hidden w-16 shrink-0 flex-col rounded-3xl bg-card p-3 shadow-sm md:flex xl:w-60 xl:p-5">
        <Link to="/" className="mb-6 flex items-center justify-center gap-2 xl:mb-8 xl:justify-start xl:px-2"><span className="grid size-8 shrink-0 place-items-center rounded-lg bg-primary text-primary-foreground"><Play className="size-4 fill-current" /></span><span className="hidden text-lg font-bold text-ink xl:block">LumiLearn</span></Link>
        <nav className="flex flex-col gap-1">{items.map((item) => { const active = isActive(item.to, item.label); return <Link key={item.label} to={item.to} hash={item.label === "Schedule" ? "schedule" : undefined} title={item.label} aria-current={active ? "page" : undefined} className={`flex items-center justify-center gap-3 rounded-xl px-2 py-3 text-sm font-medium transition-colors xl:justify-start xl:px-4 ${active ? "bg-accent text-accent-foreground" : "text-ink hover:bg-muted"}`}><item.icon className="size-4 shrink-0" /><span className="hidden flex-1 text-left xl:block">{item.label}</span></Link>; })}</nav>
        <button type="button" title="Study plan" className="mt-auto grid size-10 place-items-center self-center rounded-xl bg-accent text-primary xl:hidden"><Crown className="size-4" /></button>
        <div className="mt-auto hidden rounded-2xl bg-accent p-4 xl:block"><div className="mb-4 grid h-24 place-items-center rounded-xl bg-card/60"><Laptop className="size-12 text-primary" /></div><p className="font-semibold text-ink">Study smarter</p><p className="mt-1 text-xs text-muted-foreground">Build a steady routine and keep your progress moving.</p><Link to="/analytics" className="mt-4 flex w-full items-center justify-center gap-2 rounded-xl bg-ink py-2.5 text-sm font-medium text-primary-foreground">View progress <ChartNoAxesColumnIncreasing className="size-4" /></Link></div>
      </aside>
      <nav aria-label="Mobile navigation" className="fixed inset-x-3 bottom-3 z-50 flex justify-around rounded-2xl border border-border bg-card/95 p-2 shadow-lg backdrop-blur md:hidden">{mobileItems.map((item) => { const active = isActive(item.to, item.label); return <Link key={item.label} to={item.to} hash={item.label === "Schedule" ? "schedule" : undefined} aria-label={item.label} title={item.label} aria-current={active ? "page" : undefined} className={`grid size-10 shrink-0 place-items-center rounded-xl ${active ? "bg-accent text-primary" : "text-muted-foreground"}`}><item.icon className="size-5" /></Link>; })}</nav>
    </>
  );
}
