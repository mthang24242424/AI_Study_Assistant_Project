import { Bell, BookOpen, Check, Cloud, Globe2, LockKeyhole, Palette, UserRound } from "lucide-react";
import { useEffect, useState, type FormEvent, type ReactNode } from "react";
import { Link, useNavigate } from "@tanstack/react-router";
import { PageLayout, SectionCard } from "@/components/layout/PageLayout";
import { GoogleDriveConnectCard, useGoogleDriveStatus } from "@/components/pages/GoogleDrivePickerDialog";
import { useAuth } from "@/hooks/use-auth";
import { extractApiError } from "@/lib/api-client";
import { loadStudyPreferences, QUESTION_COUNT_PRESETS, saveStudyPreferences, type StudyPreferences } from "@/lib/study-preferences";
import { DIFFICULTIES, isDifficulty, parseQuestionCount } from "@/components/pages/QuizGenerationComponents";

const settingsSections = [
  { id: "profile", label: "Hồ sơ", icon: UserRound },
  { id: "preferences", label: "Tùy chọn ôn tập", icon: Palette },
  { id: "integrations", label: "Kết nối Drive", icon: Cloud },
  { id: "notifications", label: "Thông báo", icon: Bell },
  { id: "security", label: "Bảo mật", icon: LockKeyhole },
];

export function SettingsPage() {
  const drive = useGoogleDriveStatus();
  const [prefs, setPrefs] = useState<StudyPreferences>(() => loadStudyPreferences());
  const [savedNotice, setSavedNotice] = useState("");
  const [activeSection, setActiveSection] = useState("profile");
  useEffect(() => {
    if (typeof IntersectionObserver === "undefined") return;
    const observer = new IntersectionObserver(
      (entries) => {
        const visible = entries
          .filter((entry) => entry.isIntersecting)
          .toSorted((left, right) => left.boundingClientRect.top - right.boundingClientRect.top)[0];
        if (visible) setActiveSection(visible.target.id);
      },
      { rootMargin: "-15% 0px -70% 0px" },
    );
    for (const section of settingsSections) {
      const element = document.getElementById(section.id);
      if (element) observer.observe(element);
    }
    return () => observer.disconnect();
  }, []);

  function updatePrefs(patch: Partial<StudyPreferences>) {
    setPrefs((current) => {
      const next = { ...current, ...patch };
      saveStudyPreferences(next);
      return next;
    });
    setSavedNotice("Đã lưu tùy chọn học tập trên trình duyệt.");
  }

  return (
    <PageLayout title="Cài đặt" description="Quản lý hồ sơ cá nhân và các tùy chọn ôn tập mặc định.">
      <div className="grid gap-5 xl:grid-cols-[220px_minmax(0,1fr)]">
        <nav className="flex gap-2 overflow-auto xl:flex-col">
          {settingsSections.map(({ id, label, icon: Icon }) => (
            <a
              key={id}
              href={`#${id}`}
              aria-current={activeSection === id ? "location" : undefined}
              onClick={() => setActiveSection(id)}
              className={`flex shrink-0 items-center gap-2 rounded-xl px-4 py-3 text-sm ${
                activeSection === id
                  ? "bg-accent font-medium text-primary"
                  : "text-muted-foreground hover:bg-card"
              }`}
            >
              <Icon className="size-4" /> {label}
            </a>
          ))}
        </nav>
        <div className="space-y-5">
          <ProfileSection />
          <SectionCard id="preferences">
            <h2 className="font-semibold text-ink">Tùy chọn tạo đề & ôn tập</h2>
            <p className="mt-1 text-sm text-muted-foreground">Giá trị mặc định được áp dụng tự động khi bạn tạo bộ đề bằng AI.</p>
            <div className="mt-4 divide-y divide-border">
              <div className="flex flex-wrap items-center justify-between gap-3 py-4">
                <div>
                  <p className="text-sm font-medium text-ink">Mục tiêu học mỗi tuần</p>
                  <p className="mt-1 text-xs text-muted-foreground">Số giờ luyện tập mong muốn hàng tuần</p>
                </div>
                <select
                  id="settings-weekly-goal"
                  name="weeklyGoalHours"
                  aria-label="Mục tiêu học mỗi tuần"
                  value={prefs.weeklyGoalHours}
                  onChange={(event) => updatePrefs({ weeklyGoalHours: Number(event.target.value) })}
                  className="rounded-xl border bg-card px-3 py-2 text-sm text-ink"
                >
                  {[5, 10, 15, 20].map((hours) => <option key={hours} value={hours}>{hours} giờ / tuần</option>)}
                </select>
              </div>
              <div className="flex flex-wrap items-center justify-between gap-3 py-4">
                <div>
                  <p className="text-sm font-medium text-ink">Số câu hỏi mặc định</p>
                  <p className="mt-1 text-xs text-muted-foreground">Số lượng câu khởi tạo khi vào trang Tạo đề AI</p>
                </div>
                <select
                  id="settings-default-question-count"
                  name="defaultQuestionCount"
                  aria-label="Số câu hỏi mặc định"
                  value={prefs.defaultQuestionCount}
                  onChange={(event) => updatePrefs({ defaultQuestionCount: parseQuestionCount(event.target.value) })}
                  className="rounded-xl border bg-card px-3 py-2 text-sm text-ink"
                >
                  {QUESTION_COUNT_PRESETS.map((count) => <option key={count} value={count}>{count} câu</option>)}
                </select>
              </div>
              <div className="flex flex-wrap items-center justify-between gap-3 py-4">
                <div>
                  <p className="text-sm font-medium text-ink">Độ khó mặc định</p>
                  <p className="mt-1 text-xs text-muted-foreground">Mức độ câu hỏi AI ưu tiên khi sinh đề</p>
                </div>
                <select
                  id="settings-default-difficulty"
                  name="defaultDifficulty"
                  aria-label="Độ khó mặc định"
                  value={prefs.defaultDifficulty}
                  onChange={(event) => {
                    if (isDifficulty(event.target.value)) updatePrefs({ defaultDifficulty: event.target.value });
                  }}
                  className="rounded-xl border bg-card px-3 py-2 text-sm text-ink"
                >
                  {DIFFICULTIES.map((item) => <option key={item.value} value={item.value}>{item.label}</option>)}
                </select>
              </div>
            </div>
            {savedNotice && <p role="status" className="mt-3 text-xs font-medium text-success">{savedNotice}</p>}
            <p className="mt-4 flex items-center gap-2 rounded-xl bg-muted/50 p-3 text-xs text-muted-foreground"><Globe2 className="size-4" /> Ngôn ngữ giao diện: Tiếng Việt.</p>
          </SectionCard>
          <SectionCard id="integrations">
            <h2 className="font-semibold text-ink">Kết nối Google Drive</h2>
            <p className="mt-1 mb-4 text-sm text-muted-foreground">
              Liên kết Google Drive cá nhân để tải tệp lớn lên Drive của bạn và chọn tài liệu trực tiếp từ Drive.
            </p>
            <GoogleDriveConnectCard
              status={drive.status}
              loading={drive.loading}
              returnTo="/settings"
              onRefresh={() => void drive.refresh()}
            />
          </SectionCard>
          <SectionCard id="notifications">
            <h2 className="font-semibold text-ink">Thông báo</h2>
            <div className="mt-3 space-y-3">
              {([
                { key: "studyReminders", label: "Nhắc nhở bài thi đang làm dở" },
                { key: "weeklySummary", label: "Tổng hợp tiến độ hàng tuần" },
                { key: "quizSuggestions", label: "Gợi ý ôn tập từ câu trả lời sai" },
              ] as const).map((item) => (
                <label key={item.key} className="flex items-center gap-3 rounded-xl border p-3">
                  <input
                    id={`settings-notif-${item.key}`}
                    name={item.key}
                    type="checkbox"
                    checked={prefs[item.key]}
                    onChange={(event) => updatePrefs({ [item.key]: event.target.checked })}
                    className="size-4 accent-[var(--primary)]"
                  />
                  <span className="flex-1 text-sm text-ink">{item.label}</span>
                  {prefs[item.key] && <Check className="size-4 text-success" />}
                </label>
              ))}
            </div>
          </SectionCard>
          <SectionCard id="security">
            <div className="flex items-center gap-3">
              <span className="grid size-10 place-items-center rounded-xl bg-info-soft text-info"><LockKeyhole className="size-5" /></span>
              <div>
                <h2 className="font-semibold text-ink">Bảo mật tài khoản</h2>
                <p className="mt-1 text-xs text-muted-foreground">Phiên đăng nhập được bảo vệ bằng JWT HttpOnly Cookie và CSRF token.</p>
              </div>
            </div>
          </SectionCard>
        </div>
      </div>
    </PageLayout>
  );
}

function ProfileSection() {
  const { user, updateProfile } = useAuth();
  const [fullName, setFullName] = useState(user?.full_name ?? "");
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");
  const [saving, setSaving] = useState(false);
  useEffect(() => {
    setFullName(user?.full_name ?? "");
  }, [user?.full_name]);
  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); setMessage(""); setError("");
    const trimmed = fullName.trim();
    if (!trimmed) { setError("Vui lòng nhập họ và tên."); return; }
    if (trimmed.length > 100) { setError("Họ và tên tối đa 100 ký tự."); return; }
    setSaving(true);
    try { await updateProfile({ full_name: trimmed }); setMessage("Đã cập nhật họ tên."); }
    catch (cause) { setError(extractApiError(cause).message); }
    finally { setSaving(false); }
  }
  return <SectionCard id="profile"><div className="mb-5"><h2 className="font-semibold text-ink">Thông tin cá nhân</h2><p className="mt-1 text-sm text-muted-foreground">Xem và cập nhật họ tên của bạn.</p></div>
    <form noValidate onSubmit={save}><div className="flex items-center gap-4 border-b pb-5"><span className="grid size-16 place-items-center rounded-full bg-primary text-lg font-semibold text-primary-foreground">{user?.full_name.split(/\s+/).map((part) => part[0]).join("").slice(0, 2).toUpperCase()}</span><div><p className="font-semibold text-ink">{user?.email}</p><p className="mt-1 text-xs text-muted-foreground">Email tài khoản</p></div></div>
      <label htmlFor="profile-full-name" className="mt-5 block max-w-xl text-sm font-medium text-ink">Họ và tên<input id="profile-full-name" name="full_name" required minLength={1} maxLength={100} value={fullName} onChange={(event) => setFullName(event.target.value)} className="mt-2 w-full rounded-xl border bg-card px-3 py-3 text-sm font-normal" /></label>
      {error && <p role="alert" className="mt-3 text-sm text-destructive">{error}</p>}{message && <p role="status" className="mt-3 text-sm text-success">{message}</p>}
      <div className="mt-5 flex justify-end"><button disabled={saving} className="rounded-xl bg-primary px-4 py-2.5 text-sm font-semibold text-primary-foreground disabled:opacity-60">{saving ? "Đang lưu…" : "Lưu thay đổi"}</button></div>
    </form>
  </SectionCard>;
}

const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

export function LoginPage() {
  const { login } = useAuth();
  const navigate = useNavigate();
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [error, setError] = useState("");
  const [submitting, setSubmitting] = useState(false);
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); setError("");
    if (!EMAIL_PATTERN.test(email.trim())) { setError("Vui lòng nhập địa chỉ email hợp lệ."); return; }
    if (!password) { setError("Vui lòng nhập mật khẩu."); return; }
    setSubmitting(true);
    try { await login({ email: email.trim(), password }); await navigate({ to: "/" }); }
    catch (cause) { setError(extractApiError(cause).message); }
    finally { setSubmitting(false); }
  }
  return <AuthFrame title="Chào mừng bạn trở lại" description="Đăng nhập để tiếp tục hành trình học tập."><form noValidate onSubmit={submit}>
    <label htmlFor="login-email" className="block text-sm font-medium text-ink">Email<input id="login-email" name="email" required type="email" autoComplete="email" value={email} onChange={(event) => setEmail(event.target.value)} className="mt-2 w-full rounded-xl border bg-card px-3 py-3 text-sm font-normal" placeholder="ban@example.com" /></label>
    <label htmlFor="login-password" className="mt-4 block text-sm font-medium text-ink">Mật khẩu<input id="login-password" name="password" required type="password" autoComplete="current-password" value={password} onChange={(event) => setPassword(event.target.value)} className="mt-2 w-full rounded-xl border bg-card px-3 py-3 text-sm font-normal" placeholder="Nhập mật khẩu" /></label>
    {error && <p role="alert" className="mt-3 text-sm text-destructive">{error}</p>}
    <button disabled={submitting} className="mt-5 w-full rounded-xl bg-primary px-4 py-3 text-sm font-semibold text-primary-foreground disabled:opacity-60">{submitting ? "Đang đăng nhập…" : "Đăng nhập"}</button>
    <p className="mt-5 text-center text-sm text-muted-foreground">Chưa có tài khoản? <Link to="/register" className="font-semibold text-primary">Tạo tài khoản</Link></p>
  </form></AuthFrame>;
}

export function RegisterPage() {
  const { register } = useAuth();
  const navigate = useNavigate();
  const [fullName, setFullName] = useState("");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [error, setError] = useState("");
  const [submitting, setSubmitting] = useState(false);
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); setError("");
    const trimmedName = fullName.trim();
    if (!trimmedName) { setError("Vui lòng nhập họ và tên."); return; }
    if (trimmedName.length > 100) { setError("Họ và tên tối đa 100 ký tự."); return; }
    if (!EMAIL_PATTERN.test(email.trim())) { setError("Vui lòng nhập địa chỉ email hợp lệ."); return; }
    if (password.length < 8) { setError("Mật khẩu phải có ít nhất 8 ký tự."); return; }
    setSubmitting(true);
    try { await register({ full_name: trimmedName, email: email.trim(), password }); await navigate({ to: "/login" }); }
    catch (cause) { setError(extractApiError(cause).message); }
    finally { setSubmitting(false); }
  }
  return <AuthFrame title="Tạo tài khoản" description="Bắt đầu xây dựng thói quen học tập mỗi ngày."><form noValidate onSubmit={submit}>
    <label htmlFor="register-full-name" className="block text-sm font-medium text-ink">Họ và tên<input id="register-full-name" name="full_name" required maxLength={100} autoComplete="name" value={fullName} onChange={(event) => setFullName(event.target.value)} className="mt-2 w-full rounded-xl border bg-card px-3 py-3 text-sm font-normal" placeholder="Tên của bạn" /></label>
    <label htmlFor="register-email" className="mt-4 block text-sm font-medium text-ink">Email<input id="register-email" name="email" required type="email" autoComplete="email" value={email} onChange={(event) => setEmail(event.target.value)} className="mt-2 w-full rounded-xl border bg-card px-3 py-3 text-sm font-normal" placeholder="ban@example.com" /></label>
    <label htmlFor="register-password" className="mt-4 block text-sm font-medium text-ink">Mật khẩu<input id="register-password" name="password" required minLength={8} type="password" autoComplete="new-password" value={password} onChange={(event) => setPassword(event.target.value)} className="mt-2 w-full rounded-xl border bg-card px-3 py-3 text-sm font-normal" placeholder="Ít nhất 8 ký tự" /></label>
    {error && <p role="alert" className="mt-3 text-sm text-destructive">{error}</p>}
    <button disabled={submitting} className="mt-5 w-full rounded-xl bg-primary px-4 py-3 text-sm font-semibold text-primary-foreground disabled:opacity-60">{submitting ? "Đang tạo tài khoản…" : "Tạo tài khoản"}</button>
    <p className="mt-5 text-center text-sm text-muted-foreground">Đã có tài khoản? <Link to="/login" className="font-semibold text-primary">Đăng nhập</Link></p>
  </form></AuthFrame>;
}

function AuthFrame({ title, description, children }: { title: string; description: string; children: ReactNode }) {
  return <main className="grid min-h-screen bg-background lg:grid-cols-[minmax(0,1fr)_minmax(440px,.9fr)]"><section className="hidden flex-col justify-between bg-primary p-10 text-primary-foreground lg:flex"><Link to="/" className="flex items-center gap-3"><span className="grid size-10 place-items-center rounded-xl bg-primary-foreground/15"><BookOpen className="size-5" /></span><span className="text-xl font-bold">AI Study Assistant</span></Link><div className="max-w-xl"><p className="text-sm font-medium text-primary-foreground/70">KHÔNG GIAN HỌC TẬP CỦA BẠN</p><h2 className="mt-4 text-4xl font-semibold leading-tight">Mỗi buổi học là một bước tiến.</h2><p className="mt-4 max-w-md text-base leading-7 text-primary-foreground/75">Sắp xếp tài liệu, biến ghi chú thành câu hỏi luyện tập và theo dõi tiến độ học tập của bạn.</p></div><p className="text-xs text-primary-foreground/60">AI Study Assistant · Học tập chủ động</p></section><section className="flex items-center justify-center px-5 py-10 sm:px-8"><div className="w-full max-w-md"><Link to="/" className="mb-9 flex items-center justify-center gap-2 text-lg font-bold text-ink lg:hidden"><span className="grid size-8 place-items-center rounded-lg bg-primary text-primary-foreground"><BookOpen className="size-4" /></span>AI Study Assistant</Link><p className="text-xs font-semibold uppercase tracking-[0.16em] text-primary">AI Study Assistant</p><h1 className="mt-2 text-3xl font-semibold text-ink">{title}</h1><p className="mt-2 text-sm text-muted-foreground">{description}</p><div className="mt-7 rounded-3xl bg-card p-5 shadow-sm sm:p-7">{children}</div><p className="mt-6 text-center text-xs text-muted-foreground">Bằng việc tiếp tục, bạn đồng ý với <span className="font-medium text-ink">Điều khoản sử dụng</span> và <span className="font-medium text-ink">Chính sách quyền riêng tư</span>.</p></div></section></main>;
}



