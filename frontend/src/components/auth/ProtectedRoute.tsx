import { useEffect, type ReactNode } from "react";
import { useNavigate, useRouterState } from "@tanstack/react-router";
import { useAuth } from "@/hooks/use-auth";

const PUBLIC_PATHS = new Set(["/login", "/register"]);

/** Protects application routes while keeping authentication pages public. */
export function ProtectedRoute({ children }: { children: ReactNode }) {
  const { isAuthenticated, isLoading } = useAuth();
  const pathname = useRouterState({ select: (state) => state.location.pathname });
  const navigate = useNavigate();
  const isPublicPath = PUBLIC_PATHS.has(pathname);

  useEffect(() => {
    if (!isLoading && !isAuthenticated && !isPublicPath) {
      void navigate({ to: "/login", replace: true });
    }
  }, [isAuthenticated, isLoading, isPublicPath, navigate]);

  if (isPublicPath || (isAuthenticated && !isLoading)) return children;

  return (
    <main className="grid min-h-screen place-items-center bg-background" aria-live="polite">
      <p className="text-sm text-muted-foreground">
        {isLoading ? "Đang kiểm tra phiên đăng nhập…" : "Đang chuyển đến trang đăng nhập…"}
      </p>
    </main>
  );
}
