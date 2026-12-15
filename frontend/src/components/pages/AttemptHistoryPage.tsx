import { useCallback, useEffect, useState } from "react";
import { Link } from "@tanstack/react-router";
import { AlertCircle, ArrowLeft, ArrowRight, History, LoaderCircle } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { PageLayout, SectionCard } from "@/components/layout/PageLayout";
import { extractApiError } from "@/lib/api-client";
import { fetchAttemptHistory, type AttemptHistoryPage as HistoryPage } from "@/lib/attempt-api";

export function AttemptHistoryPage() {
  const [data, setData] = useState<HistoryPage | null>(null);
  const [page, setPage] = useState(0);
  const [subjectId, setSubjectId] = useState("");
  const [quizId, setQuizId] = useState("");
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [attemptType, setAttemptType] = useState("");
  const [filters, setFilters] = useState({ subjectId: "", quizId: "", from: "", to: "", attemptType: "" });
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  const load = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      setData(await fetchAttemptHistory({ page, size: 10, ...filters }));
    } catch (cause) {
      setError(extractApiError(cause).message);
    } finally {
      setLoading(false);
    }
  }, [page, filters]);

  useEffect(() => { void load(); }, [load]);
  const applyFilters = (event: React.FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    setPage(0);
    setFilters({ subjectId, quizId, from, to, attemptType });
  };
  const localDate = (value: string) => value ? new Date(value).toLocaleString("vi-VN") : "—";

  return <PageLayout title="Lịch sử làm bài" description="Xem lại các lượt thi và kết quả đã được lưu theo snapshot."
    action={<Button asChild variant="outline"><Link to="/quizzes"><ArrowLeft /> Danh sách bộ đề</Link></Button>}>
    <SectionCard>
      <form onSubmit={applyFilters} className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
        <label className="space-y-1 text-xs text-muted-foreground">Mã môn học<Input value={subjectId} onChange={(event) => setSubjectId(event.target.value)} placeholder="UUID môn học" /></label>
        <label className="space-y-1 text-xs text-muted-foreground">Mã bộ đề<Input value={quizId} onChange={(event) => setQuizId(event.target.value)} placeholder="UUID bộ đề" /></label>
        <label className="space-y-1 text-xs text-muted-foreground">Từ ngày<Input type="datetime-local" value={from} onChange={(event) => setFrom(event.target.value)} /></label>
        <label className="space-y-1 text-xs text-muted-foreground">Đến ngày<Input type="datetime-local" value={to} onChange={(event) => setTo(event.target.value)} /></label>
        <label className="space-y-1 text-xs text-muted-foreground">Loại lượt thi<select value={attemptType} onChange={(event) => setAttemptType(event.target.value)} className="h-10 w-full rounded-xl border bg-background px-3 text-sm text-foreground"><option value="">Tất cả</option><option value="NORMAL">Làm bài thường</option><option value="WRONG_ANSWER_REVIEW">Ôn câu sai</option></select></label>
        <div className="flex items-end"><Button type="submit">Lọc lịch sử</Button></div>
      </form>
    </SectionCard>

    <SectionCard>
      {loading ? <div className="flex justify-center gap-2 py-10 text-sm text-muted-foreground"><LoaderCircle className="size-4 animate-spin" /> Đang tải lịch sử…</div>
        : error ? <div className="flex items-center gap-2 text-sm text-destructive"><AlertCircle className="size-4" /><p role="alert">{error}</p><Button variant="outline" onClick={() => void load()}>Thử lại</Button></div>
          : !data?.content.length ? <div className="py-10 text-center"><History className="mx-auto size-8 text-muted-foreground" /><p className="mt-2 font-medium">Chưa có lượt thi phù hợp</p><p className="mt-1 text-sm text-muted-foreground">Thử đổi bộ lọc hoặc bắt đầu làm một bộ đề.</p></div>
            : <>
              <div className="overflow-x-auto"><table className="w-full min-w-[760px] text-left text-sm"><thead><tr className="border-b text-xs text-muted-foreground"><th className="pb-3 pr-3 font-medium">Bộ đề / Môn học</th><th className="pb-3 pr-3 font-medium">Ngày làm</th><th className="pb-3 pr-3 font-medium">Loại</th><th className="pb-3 pr-3 font-medium">Điểm</th><th className="pb-3 pr-3 font-medium">Số câu đúng</th><th className="pb-3 font-medium">Kết quả</th></tr></thead><tbody>{data.content.map((item) => <tr key={item.attempt_id} className="border-b last:border-0"><td className="py-4 pr-3"><p className="font-medium text-ink">{item.quiz_title}</p><p className="text-xs text-muted-foreground">{item.subject_name}</p></td><td className="py-4 pr-3">{localDate(item.started_at)}</td><td className="py-4 pr-3">{item.attempt_type === "NORMAL" ? "Thường" : "Ôn câu sai"}</td><td className="py-4 pr-3">{item.score == null ? "Đang làm" : `${Number(item.score).toFixed(2)} / 10`}</td><td className="py-4 pr-3">{item.correct_count == null ? "—" : `${item.correct_count} / ${item.total_questions}`}</td><td className="py-4"><Button asChild size="sm" variant="outline" disabled={item.status === "IN_PROGRESS"}><Link to="/attempts/$id/result" params={{ id: item.attempt_id }}>Xem kết quả</Link></Button></td></tr>)}</tbody></table></div>
              <div className="mt-4 flex items-center justify-between text-sm text-muted-foreground"><span>{data.totalElements} lượt thi · Trang {data.page + 1} / {Math.max(data.totalPages, 1)}</span><div className="flex gap-2"><Button size="sm" variant="outline" disabled={page === 0} onClick={() => setPage((current) => current - 1)}><ArrowLeft /> Trước</Button><Button size="sm" variant="outline" disabled={page + 1 >= data.totalPages} onClick={() => setPage((current) => current + 1)}>Sau <ArrowRight /></Button></div></div>
            </>}
    </SectionCard>
  </PageLayout>;
}
