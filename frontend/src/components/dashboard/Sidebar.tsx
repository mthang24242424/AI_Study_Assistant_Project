import {
  BookOpen,
  ChartNoAxesColumnIncreasing,
  Crown,
  FileText,
  History,
  Laptop,
  LayoutGrid,
  LibraryBig,
  Play,
  Settings,
  Sparkles,
} from "lucide-react";
import { Link, useRouterState } from "@tanstack/react-router";

const items = [
  { label: "Tổng quan", to: "/dashboard", icon: LayoutGrid },
  { label: "Môn học", to: "/subjects", icon: BookOpen },
  { label: "Tài liệu", to: "/documents", icon: FileText },
  { label: "Tạo đề AI", to: "/quiz-generator", icon: Sparkles },
  { label: "Bộ đề", to: "/quizzes", icon: LibraryBig },
  { label: "Lịch sử thi", to: "/attempts", icon: History },
  { label: "Thống kê", to: "/analytics", icon: ChartNoAxesColumnIncreasing },
  { label: "Cài đặt", to: "/settings", icon: Settings },
] as const;

const mobileItems = items;

export function Sidebar() {
  const location = useRouterState({
    select: (state) => ({ pathname: state.location.pathname }),
  });

  const isActive = (to: string) => {
    if (to === "/dashboard") {
      return location.pathname === "/" || location.pathname === "/dashboard";
    }
    return location.pathname === to || location.pathname.startsWith(`${to}/`);
  };

  return (
    <>
      <aside className="h-full w-16 shrink-0 flex-col overflow-y-auto rounded-3xl bg-card p-3 shadow-sm flex xl:w-60 xl:p-5">
        <Link
          to="/"
          className="mb-6 flex items-center justify-center gap-2 xl:mb-8 xl:justify-start xl:px-2"
        >
          <span className="grid size-8 shrink-0 place-items-center rounded-lg bg-primary text-primary-foreground">
            <Play className="size-4 fill-current" />
          </span>
          <span className="hidden text-lg font-bold text-ink xl:block">LumiLearn</span>
        </Link>
        <nav aria-label="Điều hướng chính" className="flex flex-col gap-1">
          {items.map((item) => {
            const active = isActive(item.to);
            return (
              <Link
                key={item.label}
                to={item.to}
                title={item.label}
                aria-current={active ? "page" : undefined}
                className={`flex items-center justify-center gap-3 rounded-xl px-2 py-3 text-sm font-medium transition-colors xl:justify-start xl:px-4 ${
                  active ? "bg-accent text-accent-foreground" : "text-ink hover:bg-muted"
                }`}
              >
                <item.icon className="size-4 shrink-0" />
                <span className="hidden flex-1 text-left xl:block">{item.label}</span>
              </Link>
            );
          })}
        </nav>
        <Link
          to="/analytics"
          title="Xem thống kê tiến độ"
          className="mt-auto grid size-10 place-items-center self-center rounded-xl bg-accent text-primary xl:hidden"
        >
          <Crown className="size-4" />
        </Link>
        <div className="mt-auto hidden rounded-2xl bg-accent p-4 xl:block">
          <div className="mb-4 grid h-24 place-items-center rounded-xl bg-card/60">
            <Laptop className="size-12 text-primary" />
          </div>
          <p className="font-semibold text-ink">Ôn tập hiệu quả</p>
          <p className="mt-1 text-xs text-muted-foreground">
            Tải tài liệu, sinh đề AI và luyện tập đều đặn mỗi ngày.
          </p>
          <Link
            to="/quiz-generator"
            className="mt-4 flex w-full items-center justify-center gap-2 rounded-xl bg-ink py-2.5 text-sm font-medium text-primary-foreground"
          >
            Tạo đề ngay <Sparkles className="size-4" />
          </Link>
        </div>
      </aside>
      <nav
        aria-label="Điều hướng di động"
        className="fixed inset-x-3 bottom-3 z-50 flex justify-around rounded-2xl border border-border bg-card/95 p-2 shadow-lg backdrop-blur md:hidden"
      >
        {mobileItems.map((item) => {
          const active = isActive(item.to);
          return (
            <Link
              key={item.label}
              to={item.to}
              aria-label={item.label}
              title={item.label}
              aria-current={active ? "page" : undefined}
              className={`grid size-10 shrink-0 place-items-center rounded-xl ${
                active ? "bg-accent text-primary" : "text-muted-foreground"
              }`}
            >
              <item.icon className="size-5" />
            </Link>
          );
        })}
      </nav>
    </>
  );
}
