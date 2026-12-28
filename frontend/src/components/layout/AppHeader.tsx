import { Bell, BookOpen, Clock3, GraduationCap, LogOut, Search, Sparkles } from "lucide-react";
import { Link, useNavigate } from "@tanstack/react-router";
import { useEffect, useMemo, useRef, useState, type FormEvent } from "react";
import { getInitials, useAuth } from "@/hooks/use-auth";
import { fetchAttemptHistory, type AttemptHistoryItem } from "@/lib/attempt-api";
import { fetchSubjectQuizzes } from "@/lib/quiz-api";
import { fetchSubjects } from "@/lib/subject-api";
import { loadStudyPreferences } from "@/lib/study-preferences";
import type { QuizSummary } from "@/types/quiz";
import type { Subject } from "@/types/subject";

export function AppHeader() {
  const { user, logout } = useAuth();
  const navigate = useNavigate();
  const [error, setError] = useState("");
  const [query, setQuery] = useState("");
  const [searchOpen, setSearchOpen] = useState(false);
  const [subjects, setSubjects] = useState<Subject[]>([]);
  const [quizzes, setQuizzes] = useState<QuizSummary[]>([]);
  const [searchLoaded, setSearchLoaded] = useState(false);
  const [notifOpen, setNotifOpen] = useState(false);
  const [inProgress, setInProgress] = useState<AttemptHistoryItem[]>([]);
  const [notifLoaded, setNotifLoaded] = useState(false);
  const [studyRemindersEnabled, setStudyRemindersEnabled] = useState(
    () => loadStudyPreferences().studyReminders,
  );
  const searchBoxRef = useRef<HTMLDivElement>(null);
  const notifBoxRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    function handleOutsideClick(event: MouseEvent) {
      const target = event.target;
      if (!(target instanceof Node)) return;
      if (searchBoxRef.current && !searchBoxRef.current.contains(target)) {
        setSearchOpen(false);
      }
      if (notifBoxRef.current && !notifBoxRef.current.contains(target)) {
        setNotifOpen(false);
      }
    }
    document.addEventListener("mousedown", handleOutsideClick);
    return () => document.removeEventListener("mousedown", handleOutsideClick);
  }, []);

  async function ensureSearchData() {
    if (searchLoaded) return;
    setSearchLoaded(true);
    try {
      const subjectItems = await fetchSubjects();
      setSubjects(subjectItems);
      const quizPages = await Promise.all(
        subjectItems.slice(0, 10).map((subject) => fetchSubjectQuizzes(subject.id, 0, 20)),
      );
      setQuizzes(quizPages.flatMap((page) => page.content));
    } catch {
      // Quick search silently ignores transient errors.
    }
  }

  async function toggleNotifications() {
    const next = !notifOpen;
    setNotifOpen(next);
    setError("");
    if (next) {
      const remindersEnabled = loadStudyPreferences().studyReminders;
      setStudyRemindersEnabled(remindersEnabled);
      if (!remindersEnabled) {
        setInProgress([]);
        setNotifLoaded(false);
        return;
      }
    }
    if (next && !notifLoaded) {
      try {
        const history = await fetchAttemptHistory({ page: 0, size: 10 });
        setInProgress(history.content.filter((item) => item.status === "IN_PROGRESS"));
        setNotifLoaded(true);
      } catch {
        setError("Không thể tải thông báo. Vui lòng thử lại.");
      }
    }
  }

  const matchedSubjects = useMemo(() => {
    const keyword = query.trim().toLowerCase();
    if (!keyword) return subjects.slice(0, 3);
    return subjects.filter((item) => item.name.toLowerCase().includes(keyword)).slice(0, 4);
  }, [subjects, query]);

  const matchedQuizzes = useMemo(() => {
    const keyword = query.trim().toLowerCase();
    if (!keyword) return quizzes.slice(0, 3);
    return quizzes
      .filter(
        (item) =>
          item.title.toLowerCase().includes(keyword) ||
          item.subjectName.toLowerCase().includes(keyword),
      )
      .slice(0, 4);
  }, [quizzes, query]);

  async function handleSearchSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setSearchOpen(false);
    const trimmed = query.trim();
    await navigate({ to: "/subjects", search: trimmed ? { search: trimmed } : {} });
  }

  async function signOut() {
    setError("");
    try {
      await logout();
    } catch {
      setError("Không thể kết nối để đăng xuất. Phiên trên thiết bị này đã được xóa.");
    } finally {
      await navigate({ to: "/login", replace: true });
    }
  }

  return (
    <header className="grid grid-cols-[minmax(0,1fr)_auto] items-center gap-4 rounded-3xl bg-card p-4 shadow-sm sm:flex md:p-5">
      <div className="min-w-0 flex-1">
        <p className="truncate text-sm font-semibold text-ink">
          Xin chào, {user?.full_name} 👋
        </p>
        <p className="text-xs text-muted-foreground">Không gian học tập cá nhân của bạn.</p>
      </div>

      <div ref={searchBoxRef} className="relative hidden lg:block">
        <form
          onSubmit={(event) => void handleSearchSubmit(event)}
          className="flex w-72 items-center gap-2 rounded-xl border bg-background px-3 py-2"
        >
          <Search className="size-4 text-muted-foreground" />
          <input
            id="header-search"
            name="search"
            aria-label="Tìm kiếm"
            value={query}
            onFocus={() => {
              setSearchOpen(true);
              void ensureSearchData();
            }}
            onChange={(event) => {
              setQuery(event.target.value);
              setSearchOpen(true);
            }}
            placeholder="Tìm môn học, bộ đề…"
            className="w-full bg-transparent text-sm outline-hidden"
          />
        </form>
        {searchOpen && (
          <div className="absolute right-0 top-12 z-40 w-80 rounded-2xl border bg-card p-3 shadow-lg">
            {matchedSubjects.length === 0 && matchedQuizzes.length === 0 ? (
              <p className="py-3 text-center text-xs text-muted-foreground">
                Không có môn học hay bộ đề phù hợp.
              </p>
            ) : (
              <div className="space-y-3 text-xs">
                {matchedSubjects.length > 0 && (
                  <div>
                    <p className="mb-1.5 px-2 font-semibold uppercase tracking-wide text-muted-foreground">
                      Môn học
                    </p>
                    <div className="space-y-1">
                      {matchedSubjects.map((subject) => (
                        <Link
                          key={subject.id}
                          to="/subjects/$id"
                          params={{ id: subject.id }}
                          onClick={() => setSearchOpen(false)}
                          className="flex items-center gap-2 rounded-xl px-2 py-2 text-sm text-ink hover:bg-muted"
                        >
                          <BookOpen className="size-4 shrink-0 text-primary" />
                          <span className="truncate">{subject.name}</span>
                        </Link>
                      ))}
                    </div>
                  </div>
                )}
                {matchedQuizzes.length > 0 && (
                  <div>
                    <p className="mb-1.5 px-2 font-semibold uppercase tracking-wide text-muted-foreground">
                      Bộ đề
                    </p>
                    <div className="space-y-1">
                      {matchedQuizzes.map((quiz) => (
                        <Link
                          key={quiz.id}
                          to="/quizzes/$id"
                          params={{ id: quiz.id }}
                          onClick={() => setSearchOpen(false)}
                          className="flex items-center gap-2 rounded-xl px-2 py-2 text-sm text-ink hover:bg-muted"
                        >
                          <GraduationCap className="size-4 shrink-0 text-success" />
                          <span className="min-w-0 flex-1 truncate">{quiz.title}</span>
                        </Link>
                      ))}
                    </div>
                  </div>
                )}
              </div>
            )}
          </div>
        )}
      </div>

      <div ref={notifBoxRef} className="relative">
        <button
          type="button"
          aria-label="Thông báo"
          aria-expanded={notifOpen}
          onClick={() => void toggleNotifications()}
          className="relative grid size-9 place-items-center rounded-xl hover:bg-muted"
        >
          <Bell className="size-5 text-ink" />
          {studyRemindersEnabled && inProgress.length > 0 && (
            <span className="absolute right-1.5 top-1.5 size-2 rounded-full bg-primary" />
          )}
        </button>
        {notifOpen && (
          <div className="absolute right-0 top-11 z-40 w-80 rounded-2xl border bg-card p-4 shadow-lg">
            <p className="text-sm font-semibold text-ink">Hoạt động cần chú ý</p>
            {!studyRemindersEnabled ? (
              <p className="mt-3 text-xs text-muted-foreground">
                Nhắc nhở bài thi đang làm dở đã tắt trong phần cài đặt.
              </p>
            ) : inProgress.length > 0 ? (
              <ul className="mt-3 space-y-2">
                {inProgress.slice(0, 4).map((attempt) => (
                  <li key={attempt.attempt_id}>
                    <Link
                      to="/exam/$attemptId"
                      params={{ attemptId: attempt.attempt_id }}
                      onClick={() => setNotifOpen(false)}
                      className="flex items-start gap-2 rounded-xl border p-2.5 text-xs hover:bg-muted"
                    >
                      <Clock3 className="mt-0.5 size-4 shrink-0 text-warning" />
                      <span className="min-w-0">
                        <span className="block font-medium text-ink">
                          Tiếp tục: {attempt.quiz_title}
                        </span>
                        <span className="text-muted-foreground">{attempt.subject_name}</span>
                      </span>
                    </Link>
                  </li>
                ))}
              </ul>
            ) : (
              <div className="mt-3 space-y-2 text-xs text-muted-foreground">
                <p>Không có bài thi nào đang làm dở.</p>
                <Link
                  to="/quiz-generator"
                  onClick={() => setNotifOpen(false)}
                  className="inline-flex items-center gap-1.5 font-medium text-primary hover:underline"
                >
                  <Sparkles className="size-3.5" /> Tạo bộ đề mới từ tài liệu
                </Link>
              </div>
            )}
          </div>
        )}
      </div>

      <div className="flex items-center gap-3">
        <span className="grid size-9 place-items-center rounded-full bg-primary text-xs font-semibold text-primary-foreground">
          {getInitials(user?.full_name)}
        </span>
        <button
          type="button"
          onClick={() => void signOut()}
          className="flex items-center gap-2 rounded-xl border px-3 py-2 text-xs font-medium text-ink hover:bg-muted"
        >
          <LogOut className="size-4" />
          <span className="hidden sm:inline">Đăng xuất</span>
        </button>
      </div>
      {error && (
        <p role="status" className="col-span-full text-xs text-muted-foreground">
          {error}
        </p>
      )}
    </header>
  );
}
