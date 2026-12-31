import { useCallback, useEffect, useState } from "react";
import { Link } from "@tanstack/react-router";
import { Activity, AlertCircle, BookOpen, ClipboardCheck, LoaderCircle, Target } from "lucide-react";
import { CartesianGrid, Line, LineChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from "recharts";
import { Button } from "@/components/ui/button";
import { MathText } from "@/components/ui/MathText";
import { PageLayout, SectionCard, StatCard } from "@/components/layout/PageLayout";
import { fetchAnalyticsOverview, fetchAnalyticsProgress, fetchSubjectAnalytics, fetchCommonMistakes, type AnalyticsOverview, type AnalyticsProgressPoint, type AnalyticsSubject, type CommonMistake } from "@/lib/analytics-api";
import { fetchSubjects } from "@/lib/subject-api";
import { extractApiError } from "@/lib/api-client";
import type { Subject } from "@/types/subject";

function ScoreTooltip({ active, payload }: { active?: boolean; payload?: { payload: AnalyticsProgressPoint }[] }) {
  const point = active ? payload?.[0]?.payload : undefined;
  if (!point) return null;
  return <div className="rounded-xl border bg-card p-3 text-xs shadow-lg"><p className="font-semibold text-ink">{point.subject_name}</p><p className="mt-1">{new Date(point.date).toLocaleString("vi-VN")}</p><p className="mt-1">Điểm: <strong>{point.score.toFixed(2)} / 10</strong></p><p>{point.attempt_type === "NORMAL" ? "Lượt thi thường" : "Ôn câu sai"}</p></div>;
}

export function AnalyticsDashboardPage() {
  const [overview, setOverview] = useState<AnalyticsOverview | null>(null);
  const [subjects, setSubjects] = useState<Subject[]>([]);
  const [subjectStats, setSubjectStats] = useState<AnalyticsSubject[]>([]);
  const [progress, setProgress] = useState<AnalyticsProgressPoint[]>([]);
  const [commonMistakes, setCommonMistakes] = useState<CommonMistake[]>([]);
  const [subjectId, setSubjectId] = useState("");
  const [attemptType, setAttemptType] = useState("");
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  const loadBase = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      const [summary, subjectList, mistakes] = await Promise.all([fetchAnalyticsOverview(), fetchSubjects(), fetchCommonMistakes()]);
      setOverview(summary);
      setSubjects(subjectList);
      setCommonMistakes(mistakes);
      const stats = await Promise.all(subjectList.map((subject) => fetchSubjectAnalytics(subject.id)));
      setSubjectStats(stats);
    } catch (cause) {
      setError(extractApiError(cause).message);
    } finally {
      setLoading(false);
    }
  }, []);

  const loadProgress = useCallback(async () => {
    try {
      setProgress(await fetchAnalyticsProgress({ ...(subjectId ? { subjectId } : {}), ...(attemptType ? { attemptType } : {}) }));
    } catch (cause) {
      setError(extractApiError(cause).message);
    }
  }, [subjectId, attemptType]);
  const chartData = progress.map((point) => ({
    ...point,
    normal_score: point.attempt_type === "NORMAL" ? point.score : null,
    review_score: point.attempt_type === "WRONG_ANSWER_REVIEW" ? point.score : null,
  }));

  useEffect(() => { void loadBase(); }, [loadBase]);
  useEffect(() => { void loadProgress(); }, [loadProgress]);

  return <PageLayout title="Tổng quan học tập" description="Theo dõi kết quả các lượt thi và tiến độ theo môn học."
    action={<Button asChild variant="outline"><Link to="/attempts">Lịch sử làm bài</Link></Button>}>
    {error && <SectionCard><div className="flex items-center gap-2 text-sm text-destructive"><AlertCircle className="size-4" /><p role="alert">{error}</p><Button variant="outline" onClick={() => { void loadBase(); void loadProgress(); }}>Thử lại</Button></div></SectionCard>}
    {loading || !overview ? <SectionCard className="flex items-center justify-center gap-2 py-12 text-muted-foreground"><LoaderCircle className="size-4 animate-spin" /> Đang tải thống kê…</SectionCard> : <>
      <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
        <StatCard label="Môn học" value={String(overview.subject_count)} note="Môn học đang hoạt động" icon={BookOpen} tone="info" />
        <StatCard label="Bộ đề" value={String(overview.quiz_count)} note="Bộ đề chưa xóa" icon={ClipboardCheck} />
        <StatCard label="Lượt thi đã chấm" value={String(overview.completed_attempt_count)} note="Gồm các lượt TIMEOUT đã chấm" icon={Activity} tone="success" />
        <StatCard label="Điểm trung bình" value={overview.average_score == null ? "—" : `${overview.average_score.toFixed(2)} / 10`} note="Mọi lượt đã chấm, gồm ôn câu sai" icon={Target} tone="warning" />
        <StatCard label="Lượt thi thường" value={String(overview.normal_attempt_count)} note={overview.normal_average_score == null ? "Chưa có điểm" : `Điểm trung bình ${overview.normal_average_score.toFixed(2)} / 10`} icon={Activity} />
        <StatCard label="Lượt ôn câu sai" value={String(overview.review_attempt_count)} note={overview.review_average_score == null ? "Chưa có điểm" : `Điểm trung bình ${overview.review_average_score.toFixed(2)} / 10`} icon={Target} tone="success" />
      </div>

      <SectionCard>
        <div className="mb-5 flex flex-wrap items-end justify-between gap-3"><div><h2 className="font-semibold text-ink">Tiến bộ điểm số</h2><p className="mt-1 text-sm text-muted-foreground">Điểm theo thời gian hoàn thành lượt thi.</p></div>
          <div className="flex flex-wrap gap-2"><label className="sr-only" htmlFor="analytics-subject">Lọc theo môn</label><select id="analytics-subject" value={subjectId} onChange={(event) => setSubjectId(event.target.value)} className="h-10 rounded-xl border bg-background px-3 text-sm"><option value="">Tất cả môn</option>{subjects.map((subject) => <option key={subject.id} value={subject.id}>{subject.name}</option>)}</select>
            <label className="sr-only" htmlFor="analytics-type">Lọc theo loại lượt thi</label><select id="analytics-type" value={attemptType} onChange={(event) => setAttemptType(event.target.value)} className="h-10 rounded-xl border bg-background px-3 text-sm"><option value="">Tất cả loại lượt</option><option value="NORMAL">Lượt thi thường</option><option value="WRONG_ANSWER_REVIEW">Ôn câu sai</option></select></div>
        </div>
        <div className="h-72 w-full">{progress.length ? <ResponsiveContainer width="100%" height="100%"><LineChart data={chartData} margin={{ top: 12, right: 16, bottom: 8, left: 0 }}><CartesianGrid strokeDasharray="3 3" vertical={false} /><XAxis dataKey="date" tickFormatter={(value: string) => new Date(value).toLocaleDateString("vi-VN", { day: "2-digit", month: "2-digit" })} minTickGap={24} /><YAxis domain={[0, 10]} width={36} /><Tooltip content={<ScoreTooltip />} /><Line type="monotone" dataKey="normal_score" name="Lượt thi thường" connectNulls stroke="var(--primary)" strokeWidth={2.5} dot={{ r: 3 }} activeDot={{ r: 5 }} /><Line type="monotone" dataKey="review_score" name="Ôn câu sai" connectNulls stroke="var(--success)" strokeWidth={2.5} dot={{ r: 3 }} activeDot={{ r: 5 }} /></LineChart></ResponsiveContainer> : <div className="grid h-full place-items-center rounded-2xl bg-muted/30 text-sm text-muted-foreground">Chưa có lượt thi phù hợp để vẽ biểu đồ.</div>}</div>
        <div className="mt-3 flex flex-wrap gap-4 text-xs text-muted-foreground"><span className="inline-flex items-center gap-2"><i className="size-2 rounded-full bg-primary" /> Lượt thi thường: {progress.filter((point) => point.attempt_type === "NORMAL").length}</span><span className="inline-flex items-center gap-2"><i className="size-2 rounded-full bg-success" /> Ôn câu sai: {progress.filter((point) => point.attempt_type === "WRONG_ANSWER_REVIEW").length}</span></div>
      </SectionCard>

      <SectionCard>
        <div className="mb-4 flex items-center justify-between gap-2"><div><h2 className="font-semibold text-ink">Thống kê theo môn</h2><p className="mt-1 text-sm text-muted-foreground">Phân biệt kết quả thi thường và ôn câu sai.</p></div><Link to="/subjects" className="text-sm font-medium text-primary">Danh sách môn</Link></div>
        {!subjectStats.length ? <p className="py-8 text-center text-sm text-muted-foreground">Bạn chưa có môn học nào.</p> : <div className="overflow-x-auto"><table className="w-full min-w-[820px] text-left text-sm"><thead><tr className="border-b text-xs text-muted-foreground"><th className="pb-3 pr-3 font-medium">Môn học</th><th className="pb-3 pr-3 font-medium">Tất cả lượt</th><th className="pb-3 pr-3 font-medium">Điểm TB</th><th className="pb-3 pr-3 font-medium">Tỷ lệ đúng</th><th className="pb-3 pr-3 font-medium">Lượt thường</th><th className="pb-3 font-medium">Ôn câu sai</th></tr></thead><tbody>{subjectStats.map((stat) => { const normal = stat.by_attempt_type.find((item) => item.attempt_type === "NORMAL"); const review = stat.by_attempt_type.find((item) => item.attempt_type === "WRONG_ANSWER_REVIEW"); return <tr key={stat.subject_id} className="border-b last:border-0"><td className="py-4 pr-3 font-medium text-ink">{stat.subject_name}</td><td className="py-4 pr-3">{stat.attempt_count}</td><td className="py-4 pr-3">{stat.average_score == null ? "—" : `${stat.average_score.toFixed(2)} / 10`}</td><td className="py-4 pr-3">{stat.correct_rate == null ? "—" : `${stat.correct_rate.toFixed(1)}%`}</td><td className="py-4 pr-3">{normal?.attempt_count ?? 0} <span className="text-xs text-muted-foreground">· {normal?.average_score == null ? "—" : `${normal.average_score.toFixed(2)} điểm`}</span></td><td className="py-4">{review?.attempt_count ?? 0} <span className="text-xs text-muted-foreground">· {review?.average_score == null ? "—" : `${review.average_score.toFixed(2)} điểm`}</span></td></tr>; })}</tbody></table></div>}
      </SectionCard>
      <SectionCard>
        <div className="mb-4"><h2 className="font-semibold text-ink">Câu hỏi thường trả lời sai</h2><p className="mt-1 text-sm text-muted-foreground">Tổng hợp từ các lượt thi thường đã chấm; cần có ít nhất một câu trả lời sai.</p></div>
        {!commonMistakes.length ? <p className="py-8 text-center text-sm text-muted-foreground">Chưa đủ dữ liệu để tổng hợp câu hỏi thường sai.</p> : <div className="overflow-x-auto"><table className="w-full min-w-[700px] text-left text-sm"><thead><tr className="border-b text-xs text-muted-foreground"><th className="pb-3 pr-3 font-medium">Câu hỏi</th><th className="pb-3 pr-3 font-medium">Chủ đề / nguồn</th><th className="pb-3 pr-3 font-medium">Lần trả lời</th><th className="pb-3 pr-3 font-medium">Trả lời sai</th><th className="pb-3 font-medium">Tỷ lệ sai</th></tr></thead><tbody>{commonMistakes.map((item) => <tr key={item.question_id} className="border-b last:border-0"><td className="max-w-lg py-4 pr-3 font-medium text-ink"><MathText text={item.question_text} /></td><td className="py-4 pr-3 text-muted-foreground">{item.topic}</td><td className="py-4 pr-3">{item.answer_count}</td><td className="py-4 pr-3">{item.wrong_count}</td><td className="py-4">{item.wrong_rate.toFixed(1)}%</td></tr>)}</tbody></table></div>}
      </SectionCard>
    </>}
  </PageLayout>;
}
