import { Bell, LogOut, Search } from "lucide-react";
import { useNavigate } from "@tanstack/react-router";
import { useState } from "react";
import { getInitials, useAuth } from "@/hooks/use-auth";

export function AppHeader() {
  const { user, logout } = useAuth();
  const navigate = useNavigate();
  const [error, setError] = useState("");
  async function signOut() {
    setError("");
    try { await logout(); }
    catch { setError("Không thể kết nối để đăng xuất. Phiên trên thiết bị này đã được xóa."); }
    finally { await navigate({ to: "/login", replace: true }); }
  }
  return <header className="grid grid-cols-[minmax(0,1fr)_auto] items-center gap-4 rounded-3xl bg-card p-4 shadow-sm sm:flex md:p-5">
    <div className="min-w-0 flex-1"><p className="truncate text-sm font-semibold text-ink">Xin chào, {user?.full_name} 👋</p><p className="text-xs text-muted-foreground">Không gian học tập cá nhân của bạn.</p></div>
    <label className="hidden w-72 items-center gap-2 rounded-xl border px-3 py-2 lg:flex"><Search className="size-4 text-muted-foreground" /><input aria-label="Tìm kiếm" placeholder="Tìm môn học, bài kiểm tra…" className="w-full bg-transparent text-sm outline-hidden" /></label>
    <button type="button" aria-label="Thông báo" className="relative grid size-9 place-items-center rounded-xl hover:bg-muted"><Bell className="size-5 text-ink" /></button>
    <div className="flex items-center gap-3"><span className="grid size-9 place-items-center rounded-full bg-primary text-xs font-semibold text-primary-foreground">{getInitials(user?.full_name)}</span><button type="button" onClick={() => void signOut()} className="flex items-center gap-2 rounded-xl border px-3 py-2 text-xs font-medium text-ink hover:bg-muted"><LogOut className="size-4" /><span className="hidden sm:inline">Đăng xuất</span></button></div>
    {error && <p role="status" className="col-span-full text-xs text-muted-foreground">{error}</p>}
  </header>;
}
