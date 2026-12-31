import { useCallback, useEffect, useState, type FormEvent } from "react";
import { Link } from "@tanstack/react-router";
import { AlertCircle, ArrowLeft, ArrowRight, History, LoaderCircle } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { PageLayout, SectionCard } from "@/components/layout/PageLayout";
import { extractApiError } from "@/lib/api-client";
import { fetchAttemptHistory, type AttemptHistoryPage as HistoryPage } from "@/lib/attempt-api";
import { fetchSubjectQuizzes } from "@/lib/quiz-api";
import { fetchSubjects } from "@/lib/subject-api";
import type { QuizSummary } from "@/types/quiz";
import type { Subject } from "@/types/subject";

function formatLocalDate(value: string): string {
  return value ? new Date(value).toLocaleString("vi-VN") : "—";
}

export function AttemptHistoryPage() {
  const [subjects, setSubjects] = useState<Subject[]>([]);
  const [quizzes, setQuizzes] = useState<QuizSummary[]>([]);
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

  useEffect(() => {
    let active = true;
    fetchSubjects()
      .then((items) => {
        if (active) setSubjects(items);
      })
      .catch(() => {
        /* Subject dropdown stays optional if loading fails. */
      });
    return () => {
      active = false;
    };
  }, []);

  useEffect(() => {
    if (!subjectId) {
      setQuizzes([]);
      setQuizId("");
      return;
    }
    let active = true;
    setQuizId("");
    fetchSubjectQuizzes(subjectId, 0, 100)
      .then((pageResult) => {
        if (active) setQuizzes(pageResult.content);
      })
      .catch(() => {
        if (active) setQuizzes([]);
      });
    return () => {
      active = false;
    };
  }, [subjectId]);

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

  useEffect(() => {
    void load();
  }, [load]);

  const applyFilters = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    setPage(0);
    setFilters({ subjectId, quizId, from, to, attemptType });
  };

  const resetFilters = () => {
    setSubjectId("");
    setQuizId("");
    setFrom("");
    setTo("");
    setAttemptType("");
    setPage(0);
    setFilters({ subjectId: "", quizId: "", from: "", to: "", attemptType: "" });
  };

  return (
    <PageLayout
      title="Lịch sử làm bài"
      description="Xem lại các lượt thi và kết quả đã được lưu theo snapshot."
      action={
        <Button asChild variant="outline">
          <Link to="/quizzes">
            <ArrowLeft /> Danh sách bộ đề
          </Link>
        </Button>
      }
    >
      <SectionCard>
        <form onSubmit={applyFilters} className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
          <label className="flex flex-col gap-1.5 text-xs font-medium text-muted-foreground">
            Môn học
            <select
              aria-label="Lọc theo môn học"
              value={subjectId}
              onChange={(event) => setSubjectId(event.target.value)}
              className="h-10 w-full rounded-xl border bg-background px-3 text-sm font-normal text-foreground"
            >
              <option value="">Tất cả môn học</option>
              {subjects.map((subject) => (
                <option key={subject.id} value={subject.id}>
                  {subject.name}
                </option>
              ))}
            </select>
          </label>
          <label className="flex flex-col gap-1.5 text-xs font-medium text-muted-foreground">
            Bộ đề
            <select
              aria-label="Lọc theo bộ đề"
              value={quizId}
              onChange={(event) => setQuizId(event.target.value)}
              disabled={!subjectId}
              className="h-10 w-full rounded-xl border bg-background px-3 text-sm font-normal text-foreground disabled:opacity-50"
            >
              <option value="">{subjectId ? "Tất cả bộ đề" : "Chọn môn học trước"}</option>
              {quizzes.map((quiz) => (
                <option key={quiz.id} value={quiz.id}>
                  {quiz.title}
                </option>
              ))}
            </select>
          </label>
          <label className="flex flex-col gap-1.5 text-xs font-medium text-muted-foreground">
            Loại lượt thi
            <select
              value={attemptType}
              onChange={(event) => setAttemptType(event.target.value)}
              className="h-10 w-full rounded-xl border bg-background px-3 text-sm font-normal text-foreground"
            >
              <option value="">Tất cả</option>
              <option value="NORMAL">Làm bài thường</option>
              <option value="WRONG_ANSWER_REVIEW">Ôn câu sai</option>
            </select>
          </label>
          <label className="flex flex-col gap-1.5 text-xs font-medium text-muted-foreground">
            Từ ngày
            <Input type="datetime-local" value={from} onChange={(event) => setFrom(event.target.value)} />
          </label>
          <label className="flex flex-col gap-1.5 text-xs font-medium text-muted-foreground">
            Đến ngày
            <Input type="datetime-local" value={to} onChange={(event) => setTo(event.target.value)} />
          </label>
          <div className="flex items-end gap-2">
            <Button type="submit">Lọc lịch sử</Button>
            <Button type="button" variant="outline" onClick={resetFilters}>
              Đặt lại
            </Button>
          </div>
        </form>
      </SectionCard>

      <SectionCard>
        {loading ? (
          <div className="flex justify-center gap-2 py-10 text-sm text-muted-foreground">
            <LoaderCircle className="size-4 animate-spin" /> Đang tải lịch sử…
          </div>
        ) : error ? (
          <div className="flex items-center gap-2 text-sm text-destructive">
            <AlertCircle className="size-4" />
            <p role="alert">{error}</p>
            <Button variant="outline" onClick={() => void load()}>
              Thử lại
            </Button>
          </div>
        ) : !data?.content.length ? (
          <div className="py-10 text-center">
            <History className="mx-auto size-8 text-muted-foreground" />
            <p className="mt-2 font-medium">Chưa có lượt thi phù hợp</p>
            <p className="mt-1 text-sm text-muted-foreground">Thử đổi bộ lọc hoặc bắt đầu làm một bộ đề.</p>
          </div>
        ) : (
          <>
            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm">
                <thead>
                  <tr className="border-b text-xs text-muted-foreground">
                    <th className="pb-3 pr-3 font-medium">Bộ đề / Môn học</th>
                    <th className="hidden pb-3 pr-3 font-medium md:table-cell">Ngày làm</th>
                    <th className="hidden pb-3 pr-3 font-medium lg:table-cell">Loại</th>
                    <th className="pb-3 pr-3 font-medium">Điểm</th>
                    <th className="hidden pb-3 pr-3 font-medium sm:table-cell">Đúng</th>
                    <th className="pb-3 text-right font-medium">Thao tác</th>
                  </tr>
                </thead>
                <tbody>
                  {data.content.map((item) => (
                    <tr key={item.attempt_id} className="border-b last:border-0">
                      <td className="max-w-[240px] py-4 pr-3">
                        <p className="truncate font-medium text-ink" title={item.quiz_title}>
                          {item.quiz_title}
                        </p>
                        <p className="truncate text-xs text-muted-foreground">
                          {item.subject_name}
                          <span className="lg:hidden">
                            {" · "}
                            {item.attempt_type === "NORMAL" ? "Thường" : "Ôn câu sai"}
                          </span>
                        </p>
                        <p className="mt-0.5 text-[11px] text-muted-foreground md:hidden">
                          {formatLocalDate(item.started_at)}
                        </p>
                      </td>
                      <td className="hidden whitespace-nowrap py-4 pr-3 text-xs text-muted-foreground md:table-cell">
                        {formatLocalDate(item.started_at)}
                      </td>
                      <td className="hidden whitespace-nowrap py-4 pr-3 lg:table-cell">
                        {item.attempt_type === "NORMAL" ? "Thường" : "Ôn câu sai"}
                      </td>
                      <td className="whitespace-nowrap py-4 pr-3 font-medium text-ink">
                        {item.score == null ? "Đang làm" : `${item.score.toFixed(2)} / 10`}
                        <span className="block text-[11px] font-normal text-muted-foreground sm:hidden">
                          {item.correct_count == null ? "—" : `${item.correct_count}/${item.total_questions} câu`}
                        </span>
                      </td>
                      <td className="hidden whitespace-nowrap py-4 pr-3 sm:table-cell">
                        {item.correct_count == null ? "—" : `${item.correct_count} / ${item.total_questions}`}
                      </td>
                      <td className="whitespace-nowrap py-4 text-right">
                        {item.status === "IN_PROGRESS" ? (
                          <Button asChild size="sm">
                            <Link to="/exam/$attemptId" params={{ attemptId: item.attempt_id }}>
                              Tiếp tục làm
                            </Link>
                          </Button>
                        ) : (
                          <Button asChild size="sm" variant="outline">
                            <Link to="/attempts/$id/result" params={{ id: item.attempt_id }}>
                              Xem kết quả
                            </Link>
                          </Button>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <div className="mt-4 flex items-center justify-between text-sm text-muted-foreground">
              <span>
                {data.totalElements} lượt thi · Trang {data.page + 1} / {Math.max(data.totalPages, 1)}
              </span>
              <div className="flex gap-2">
                <Button size="sm" variant="outline" disabled={page === 0} onClick={() => setPage((current) => current - 1)}>
                  <ArrowLeft /> Trước
                </Button>
                <Button size="sm" variant="outline" disabled={page + 1 >= data.totalPages} onClick={() => setPage((current) => current + 1)}>
                  Sau <ArrowRight />
                </Button>
              </div>
            </div>
          </>
        )}
      </SectionCard>
    </PageLayout>
  );
}
