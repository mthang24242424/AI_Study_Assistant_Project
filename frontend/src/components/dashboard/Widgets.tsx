import { useEffect, useMemo, useState } from "react";
import { Link } from "@tanstack/react-router";
import {
  Activity as ActivityIcon, ArrowDownRight, ArrowUpRight, Award, BookOpen, CheckCircle2,
  ChevronLeft, ChevronRight, CircleHelp, Clock3, Flame, GraduationCap,
  LoaderCircle, Target, Trophy,
} from "lucide-react";
import { getInitials, useAuth } from "@/hooks/use-auth";
import type { AnalyticsOverview } from "@/lib/analytics-api";
import type { AttemptHistoryItem } from "@/lib/attempt-api";
import { loadStudyPreferences } from "@/lib/study-preferences";
import type { QuizDifficulty, QuizSummary } from "@/types/quiz";

const difficultyLabels: Record<QuizDifficulty, string> = {
  EASY: "Dễ",
  MEDIUM: "Trung bình",
  HARD: "Khó",
};

const card = "min-w-0 rounded-3xl bg-card p-5 shadow-sm";
const dayMs = 24 * 60 * 60 * 1000;
const dateKey = (value: Date) => `${value.getFullYear()}-${value.getMonth()}-${value.getDate()}`;
const isSameDay = (left: Date, right: Date) => dateKey(left) === dateKey(right);
const startOfWeek = (value: Date) => {
  const date = new Date(value.getFullYear(), value.getMonth(), value.getDate());
  date.setDate(date.getDate() - ((date.getDay() + 6) % 7));
  return date;
};

function Spinner() {
  return <LoaderCircle aria-label="Đang tải" className="size-5 animate-spin text-primary" />;
}

export function Activity({ attempts, loading }: { attempts: AttemptHistoryItem[]; loading: boolean }) {
  const [today, setToday] = useState<Date | null>(null);
  const [weeklyGoalHours] = useState(() => loadStudyPreferences().weeklyGoalHours);
  useEffect(() => {
    setToday(new Date());
  }, []);
  if (!today) return <section className={`${card} grid min-h-64 place-items-center`}><Spinner /></section>;
  const thisWeekStart = startOfWeek(today);
  const lastWeekStart = new Date(thisWeekStart.getTime() - 7 * dayMs);
  const week = Array.from({ length: 7 }, (_, index) => {
    const date = new Date(thisWeekStart.getTime() + index * dayMs);
    const seconds = attempts.reduce((sum, attempt) => {
      const startedAt = new Date(attempt.started_at);
      return dateKey(startedAt) === dateKey(date) ? sum + (attempt.duration_seconds ?? 0) : sum;
    }, 0);
    return { date, hours: seconds / 3600 };
  });
  const currentHours = week.reduce((sum, day) => sum + day.hours, 0);
  const lastWeekHours = attempts.reduce((sum, attempt) => {
    const startedAt = new Date(attempt.started_at);
    return startedAt >= lastWeekStart && startedAt < thisWeekStart ? sum + (attempt.duration_seconds ?? 0) / 3600 : sum;
  }, 0);
  const weeklyChange = lastWeekHours > 0 ? Math.round(((currentHours - lastWeekHours) / lastWeekHours) * 100) : null;
  const rawScale = Math.max(weeklyGoalHours / 7, ...week.map((day) => day.hours));
  const step = Math.max(0.2, Math.ceil((rawScale / 4) * 5) / 5);
  const scale = step * 4;
  const axisLabels = [4, 3, 2, 1, 0].map(
    (index) => `${Number((step * index).toFixed(1))} giờ`,
  );

  return <section className={`${card} @container`}>
    <div className="flex flex-wrap items-center justify-between gap-2"><h2 className="font-semibold text-ink">Hoạt động học tập</h2><span className="text-xs text-muted-foreground">Mục tiêu: {weeklyGoalHours} giờ / tuần</span></div>
    <p className="mt-4 flex items-center gap-1 text-xs text-muted-foreground">
      {loading ? <Spinner /> : weeklyChange === null ? <span>Thời lượng tính từ các lượt thi đã có</span> : <>
        {weeklyChange >= 0 ? <ArrowUpRight className="size-3.5 text-success" /> : <ArrowDownRight className="size-3.5 text-warning" />}
        <span className={`font-semibold ${weeklyChange >= 0 ? "text-success" : "text-warning"}`}>{Math.abs(weeklyChange)}%</span>
        {weeklyChange >= 0 ? "nhiều hơn" : "ít hơn"} so với tuần trước
      </>}
    </p>
    <p className="mt-2 text-3xl font-semibold text-ink">{loading ? "—" : currentHours.toFixed(1)} <span className="text-xs font-normal text-muted-foreground">giờ học</span></p>
    <div className="mt-5 flex h-44 gap-2">
      <div className="hidden flex-col justify-between pb-6 text-[10px] text-muted-foreground @min-[300px]:flex">{axisLabels.map((label) => <span key={label}>{label}</span>)}</div>
      {week.map(({ date, hours }) => <div key={date.toISOString()} className="flex min-w-0 flex-1 flex-col items-center gap-2">
        <div className="flex w-full flex-1 items-end justify-center"><div className={`w-6 max-w-full rounded-md ${isSameDay(date, today) ? "bg-primary" : "bg-primary-soft"}`} style={{ height: `${hours ? Math.max(5, (hours / scale) * 100) : 0}%` }} title={`${hours.toFixed(2)} giờ`} /></div>
        <span className="w-full truncate text-center text-[11px] text-ink"><span className="hidden @min-[300px]:inline">{date.toLocaleDateString("vi-VN", { weekday: "short" })}</span><span className="@min-[300px]:hidden">{date.toLocaleDateString("vi-VN", { weekday: "narrow" })}</span></span>
      </div>)}
    </div>
  </section>;
}

export function Progress({ quizzes, attempts, loading }: { quizzes: QuizSummary[]; attempts: AttemptHistoryItem[]; loading: boolean }) {
  const completedIds = new Set(attempts.filter((attempt) => attempt.status === "COMPLETED" || attempt.status === "TIMEOUT").map((attempt) => attempt.quiz_id));
  const inProgressIds = new Set(attempts.filter((attempt) => attempt.status === "IN_PROGRESS").map((attempt) => attempt.quiz_id));
  const completed = quizzes.filter((quiz) => completedIds.has(quiz.id)).length;
  const inProgress = quizzes.filter((quiz) => !completedIds.has(quiz.id) && inProgressIds.has(quiz.id)).length;
  const upcoming = Math.max(0, quizzes.length - completed - inProgress);
  const percent = quizzes.length ? Math.round((completed / quizzes.length) * 100) : 0;
  const r = 38;
  const circumference = 2 * Math.PI * r;
  const rows = [
    { value: completed, label: "Đã hoàn thành", icon: BookOpen, tone: "bg-accent text-primary" },
    { value: inProgress, label: "Đang làm", icon: ActivityIcon, tone: "bg-warning-soft text-warning" },
    { value: upcoming, label: "Chưa bắt đầu", icon: CircleHelp, tone: "bg-success-soft text-success" },
  ];
  return <section className={card}>
    <h2 className="font-semibold text-ink">Tiến độ học tập</h2>
    <div className="relative mx-auto my-5 grid size-28 place-items-center">
      {loading ? <Spinner /> : <>
        <svg viewBox="0 0 100 100" className="absolute inset-0 size-full -rotate-90"><circle cx="50" cy="50" r={r} className="fill-none stroke-muted" strokeWidth="8" /><circle cx="50" cy="50" r={r} className="fill-none stroke-primary" strokeWidth="8" strokeLinecap="round" strokeDasharray={circumference} strokeDashoffset={circumference * (1 - percent / 100)} /></svg>
        <div className="text-center"><span className="block text-xl font-semibold text-ink">{percent}%</span><span className="text-[10px] text-muted-foreground">Hoàn thành</span></div>
      </>}
    </div>
    <ul className="divide-y">{rows.map((row) => <li key={row.label} className="flex items-center gap-3 py-2.5">
      <span className={`grid size-8 place-items-center rounded-full ${row.tone}`}><row.icon className="size-4" /></span>
      <div className="flex-1"><p className="text-sm font-semibold text-ink">{loading ? "—" : row.value}</p><p className="text-[11px] text-muted-foreground">{row.label}</p></div>
      <Link to="/quizzes" className="flex items-center gap-1 text-xs text-primary">Chi tiết <ArrowUpRight className="size-3 rotate-45" /></Link>
    </li>)}</ul>
    {!loading && quizzes.length === 0 && <p className="mt-2 text-center text-xs text-muted-foreground">Tạo bộ đề đầu tiên để theo dõi tiến độ.</p>}
  </section>;
}

const quizTones = [
  { bg: "bg-accent", fg: "text-primary", icon: BookOpen },
  { bg: "bg-success-soft", fg: "text-success", icon: GraduationCap },
  { bg: "bg-warning-soft", fg: "text-warning", icon: Target },
  { bg: "bg-info-soft", fg: "text-info", icon: CheckCircle2 },
];
const learningTabs = ["Tất cả", "Đã luyện", "Chưa bắt đầu"] as const;

export function ContinueLearning({ quizzes, attempts, loading }: { quizzes: QuizSummary[]; attempts: AttemptHistoryItem[]; loading: boolean }) {
  const [tab, setTab] = useState<(typeof learningTabs)[number]>("Tất cả");
  const practicedIds = new Set(attempts.map((attempt) => attempt.quiz_id));
  const filtered = quizzes.filter((quiz) => tab === "Tất cả" || (tab === "Đã luyện" ? practicedIds.has(quiz.id) : !practicedIds.has(quiz.id)));
  const list = filtered.slice(0, 3);
  return <section className={card}>
    <div className="flex items-center justify-between"><h2 className="font-semibold text-ink">Tiếp tục học</h2><Link to="/quizzes" className="rounded-lg bg-accent px-3 py-1 text-xs text-primary">Xem tất cả</Link></div>
    <div className="mt-3 flex min-w-0 gap-3 border-b sm:gap-4">{learningTabs.map((label) => <button key={label} type="button" onClick={() => setTab(label)} className={`-mb-px border-b-2 py-2 text-xs lg:text-sm ${tab === label ? "border-primary text-primary" : "border-transparent text-muted-foreground"}`}>{label}</button>)}</div>
    {loading ? <div className="grid min-h-56 place-items-center"><Spinner /></div> : !list.length ? <div className="grid min-h-56 place-items-center text-center"><div><BookOpen className="mx-auto size-8 text-muted-foreground" /><p className="mt-2 text-sm font-medium text-ink">{quizzes.length ? "Chưa có bộ đề trong nhóm này" : "Chưa có bộ đề"}</p><p className="mt-1 text-xs text-muted-foreground">Tạo bộ đề trong môn học để hiển thị tại đây.</p><Link to={quizzes.length ? "/subjects" : "/quiz-generator"} className="mt-3 inline-block text-sm font-medium text-primary">{quizzes.length ? "Xem môn học" : "Tạo đề bằng AI"}</Link></div></div> : <div className="mt-4 grid gap-4 sm:grid-cols-3">
      {list.map((quiz, index) => { const tone = quizTones[index % quizTones.length]; if (!tone) return null; const Icon = tone.icon; return <Link key={quiz.id} to="/quizzes/$id" params={{ id: quiz.id }} className="overflow-hidden rounded-2xl border transition hover:border-primary/40">
        <div className={`relative grid h-24 place-items-center ${tone.bg}`}><Icon className={`size-10 ${tone.fg}`} /><span className="absolute bottom-2 right-2 rounded-md bg-ink px-1.5 py-0.5 text-[10px] text-primary-foreground">{quiz.attemptCount ? `${quiz.attemptCount} lượt` : "Mới"}</span></div>
        <div className="p-3"><p className="text-[10px] text-muted-foreground">{quiz.subjectName}</p><h3 className="mt-1 line-clamp-2 min-h-10 text-sm font-medium text-ink">{quiz.title}</h3><div className="mt-3 flex flex-wrap items-center justify-between gap-2 text-[11px] text-muted-foreground"><span>{quiz.questionCount} câu · {difficultyLabels[quiz.difficulty] ?? quiz.difficulty}</span><span>{quiz.averageScore == null ? "Chưa có điểm" : `${quiz.averageScore.toFixed(1)} / 10`}</span></div></div>
      </Link>; })}
    </div>}
  </section>;
}

export function ProfileCalendar({ attempts }: { attempts: AttemptHistoryItem[] }) {
  const { user } = useAuth();
  const [today, setToday] = useState<Date | null>(null);
  const [displayMonth, setDisplayMonth] = useState(() => new Date(0));
  const [selectedDate, setSelectedDate] = useState(() => new Date(0));
  useEffect(() => {
    const currentDate = new Date();
    setToday(currentDate);
    setDisplayMonth(new Date(currentDate.getFullYear(), currentDate.getMonth(), 1));
    setSelectedDate(currentDate);
  }, []);
  const year = displayMonth.getFullYear();
  const month = displayMonth.getMonth();
  const firstWeekday = (new Date(year, month, 1).getDay() + 6) % 7;
  const daysInMonth = new Date(year, month + 1, 0).getDate();
  const cellCount = Math.ceil((firstWeekday + daysInMonth) / 7) * 7;
  const dates = Array.from({ length: cellCount }, (_, index) => new Date(year, month, index - firstWeekday + 1));
  const studyDays = useMemo(() => new Set(attempts.map((attempt) => dateKey(new Date(attempt.started_at)))), [attempts]);
  const selectedCount = attempts.filter((attempt) => isSameDay(new Date(attempt.started_at), selectedDate)).length;
  if (!today) return <section className="grid min-h-64 place-items-center rounded-3xl bg-card shadow-sm"><Spinner /></section>;
  return <section className="flex min-w-0 flex-col overflow-hidden rounded-3xl bg-card shadow-sm">
    <div className="h-16 shrink-0 bg-gradient-to-r from-accent to-warning-soft" />
    <div className="-mt-8 flex shrink-0 flex-col items-center px-4 text-center"><div className="relative grid size-16 shrink-0 place-items-center rounded-full bg-primary text-lg font-semibold text-primary-foreground ring-4 ring-card">{getInitials(user?.full_name)}<span className="absolute bottom-1 right-1 size-4 rounded-full border-2 border-card bg-success" /></div>
      <p className="mt-2 max-w-full truncate text-sm font-semibold text-ink">{user?.full_name || "Người học"}</p><p className="text-xs text-muted-foreground">Người học</p><span className="mt-2 inline-flex items-center gap-1 rounded-lg bg-accent px-2 py-0.5 text-[11px] text-primary"><Trophy className="size-3" />{attempts.length} lượt học</span>
    </div>
    <div className="mt-4 border-t px-4 pb-4 pt-3"><div className="flex items-center justify-between text-sm font-medium text-ink"><button type="button" aria-label="Tháng trước" onClick={() => setDisplayMonth((value) => new Date(value.getFullYear(), value.getMonth() - 1, 1))} className="grid size-7 place-items-center rounded-lg hover:bg-muted"><ChevronLeft className="size-4" /></button><span>{displayMonth.toLocaleDateString("vi-VN", { month: "long", year: "numeric" })}</span><button type="button" aria-label="Tháng sau" onClick={() => setDisplayMonth((value) => new Date(value.getFullYear(), value.getMonth() + 1, 1))} className="grid size-7 place-items-center rounded-lg hover:bg-muted"><ChevronRight className="size-4" /></button></div>
      <div className="mt-3 grid grid-cols-7 gap-y-1.5 text-center text-xs">{["T2", "T3", "T4", "T5", "T6", "T7", "CN"].map((day) => <span key={day} className="text-muted-foreground">{day}</span>)}
        {dates.map((date) => { const hasActivity = studyDays.has(dateKey(date)); return <button key={date.toISOString()} type="button" aria-label={`${date.toLocaleDateString("vi-VN")}${hasActivity ? ", có lượt học" : ""}`} aria-pressed={isSameDay(date, selectedDate)} onClick={() => setSelectedDate(date)} className={`relative mx-auto grid size-7 place-items-center rounded-full ${date.getMonth() !== month ? "text-muted-foreground/50" : isSameDay(date, selectedDate) ? "bg-primary text-primary-foreground" : isSameDay(date, today) ? "ring-1 ring-primary text-primary" : "text-ink hover:bg-muted"}`}>
          {date.getDate()}{hasActivity && <span className={`absolute bottom-0.5 size-1 rounded-full ${isSameDay(date, selectedDate) ? "bg-primary-foreground" : "bg-success"}`} />}
        </button>; })}
      </div><p className="mt-2 text-center text-[11px] text-muted-foreground">{selectedCount ? `${selectedCount} lượt học trong ngày đã chọn` : "Không có lượt học trong ngày đã chọn"}</p>
    </div>
  </section>;
}

export function TodayPlan({ quizzes, attempts, loading }: { quizzes: QuizSummary[]; attempts: AttemptHistoryItem[]; loading: boolean }) {
  const inProgress = attempts.filter((attempt) => attempt.status === "IN_PROGRESS").slice(0, 3);
  const practicedIds = new Set(attempts.map((attempt) => attempt.quiz_id));
  const suggestions = quizzes.filter((quiz) => !practicedIds.has(quiz.id)).slice(0, Math.max(0, 3 - inProgress.length));
  return <section className={card}>
    <div><h2 className="font-semibold text-ink">Kế hoạch hôm nay</h2><p className="mt-1 text-[11px] text-muted-foreground">Gợi ý từ bộ đề và lượt thi của bạn</p></div>
    {loading ? <div className="grid min-h-40 place-items-center"><Spinner /></div> : inProgress.length || suggestions.length ? <ul className="mt-4 space-y-4">
      {inProgress.map((attempt) => <li key={attempt.attempt_id}><Link to="/exam/$attemptId" params={{ attemptId: attempt.attempt_id }} className="flex items-start gap-3"><span className="mt-0.5 grid size-5 shrink-0 place-items-center rounded border border-primary bg-primary text-primary-foreground"><ActivityIcon className="size-3.5" /></span><span className="min-w-0"><span className="block text-sm text-ink">Tiếp tục: {attempt.quiz_title}</span><span className="text-[11px] text-muted-foreground">Đang làm · {attempt.subject_name}</span></span></Link></li>)}
      {suggestions.map((quiz) => <li key={quiz.id}><Link to="/quizzes/$id" params={{ id: quiz.id }} className="flex items-start gap-3"><span className="mt-0.5 grid size-5 shrink-0 place-items-center rounded border border-border"><BookOpen className="size-3.5 text-primary" /></span><span className="min-w-0"><span className="block text-sm text-ink">Làm thử: {quiz.title}</span><span className="text-[11px] text-muted-foreground">{quiz.subjectName} · {quiz.questionCount} câu</span></span></Link></li>)}
    </ul> : <div className="grid min-h-40 place-items-center text-center"><div><CheckCircle2 className="mx-auto size-8 text-success" /><p className="mt-2 text-sm font-medium text-ink">Bạn đã luyện hết các bộ đề</p><Link to="/quiz-generator" className="mt-2 inline-block text-xs font-medium text-primary">Tạo bộ đề mới</Link></div></div>}
    <Link to="/attempts" className="mt-4 inline-flex items-center gap-1 text-xs text-primary">Xem toàn bộ lịch sử <ArrowUpRight className="size-3 rotate-45" /></Link>
  </section>;
}

export function QuickStats({ overview, loading }: { overview: AnalyticsOverview | null; loading: boolean }) {
  const stats = [
    { value: overview?.subject_count ?? 0, label: "Môn học", icon: BookOpen, tone: "bg-accent text-primary" },
    { value: overview?.quiz_count ?? 0, label: "Bộ đề", icon: GraduationCap, tone: "bg-success-soft text-success" },
    { value: overview?.completed_attempt_count ?? 0, label: "Lượt thi đã chấm", icon: Clock3, tone: "bg-warning-soft text-warning" },
    { value: overview?.average_score == null ? "—" : `${overview.average_score.toFixed(1)} / 10`, label: "Điểm trung bình", icon: Target, tone: "bg-info-soft text-info" },
  ];
  return <section className={card}><h2 className="font-semibold text-ink">Thống kê nhanh</h2><div className="mt-4 grid grid-cols-2 gap-4 lg:grid-cols-4">{stats.map((stat) => <div key={stat.label} className="flex min-w-0 items-center gap-2"><span className={`grid size-10 shrink-0 place-items-center rounded-xl ${stat.tone}`}><stat.icon className="size-5" /></span><div className="min-w-0"><p className="font-semibold text-ink">{loading ? "—" : stat.value}</p><p className="text-[11px] text-muted-foreground">{stat.label}</p></div></div>)}</div></section>;
}

export function Achievements({ overview, loading }: { overview: AnalyticsOverview | null; loading: boolean }) {
  const attempts = overview?.completed_attempt_count ?? 0;
  const average = overview?.average_score ?? 0;
  const achievements = [
    ...(attempts > 0 ? [{ title: "Bắt đầu hành trình", description: `Đã hoàn thành ${attempts} lượt thi`, icon: CheckCircle2 }] : []),
    ...(attempts >= 5 ? [{ title: "Học tập đều đặn", description: "Đã hoàn thành ít nhất 5 lượt thi", icon: Flame }] : []),
    ...(average >= 8 ? [{ title: "Điểm số nổi bật", description: `Điểm trung bình ${average.toFixed(1)} / 10`, icon: Award }] : []),
  ];
  return <section className={card}><div className="flex items-center justify-between"><h2 className="font-semibold text-ink">Thành tích</h2><span className="text-xs text-muted-foreground">{loading ? "—" : `${achievements.length} đã đạt`}</span></div>
    {loading ? <div className="grid min-h-20 place-items-center"><Spinner /></div> : achievements.length ? <div className="mt-4 space-y-3">{achievements.slice(0, 2).map((achievement) => <div key={achievement.title} className="flex items-center gap-3"><span className="grid size-10 shrink-0 place-items-center rounded-full bg-accent text-primary"><achievement.icon className="size-5" /></span><div className="min-w-0"><p className="text-sm font-medium text-ink">{achievement.title}</p><p className="text-xs text-muted-foreground">{achievement.description}</p></div></div>)}</div> : <div className="mt-4 flex items-center gap-3"><span className="grid size-10 shrink-0 place-items-center rounded-full bg-accent text-primary"><Award className="size-5" /></span><div><p className="text-sm font-medium text-ink">Chưa có huy hiệu</p><p className="text-xs text-muted-foreground">Hoàn thành lượt thi đầu tiên để nhận huy hiệu.</p></div></div>}
  </section>;
}
