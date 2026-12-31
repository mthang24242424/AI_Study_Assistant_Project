import { useCallback, useEffect, useState } from "react";
import { Link, useNavigate } from "@tanstack/react-router";
import { AlertCircle, ArrowLeft, Check, Clock3, LoaderCircle } from "lucide-react";
import { Button } from "@/components/ui/button";
import { MathFigure } from "@/components/ui/MathFigure";
import { MathText } from "@/components/ui/MathText";
import { PageLayout, SectionCard } from "@/components/layout/PageLayout";
import { createWrongAnswerReview, fetchAttemptResult } from "@/lib/attempt-api";
import { extractApiError } from "@/lib/api-client";
import type { Attempt } from "@/types/attempt";

export function AttemptResultPage({ attemptId }: { attemptId: string }) {
  const [attempt, setAttempt] = useState<Attempt | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [reviewError, setReviewError] = useState("");
  const [startingReview, setStartingReview] = useState(false);
  const navigate = useNavigate();

  const load = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      const result = await fetchAttemptResult(attemptId);
      setAttempt(result);
      try { localStorage.removeItem(`attempt:${attemptId}`); } catch { /* Ignore unavailable browser storage. */ }
    } catch (cause) {
      setError(extractApiError(cause).message);
    } finally {
      setLoading(false);
    }
  }, [attemptId]);

  useEffect(() => { void load(); }, [load]);

  if (loading) return <PageLayout title="Đang tải kết quả" description="Đang lấy kết quả chính thức từ máy chủ."><SectionCard className="flex items-center justify-center gap-2 py-12 text-muted-foreground"><LoaderCircle className="size-4 animate-spin" /> Đang tải…</SectionCard></PageLayout>;
  if (error || !attempt) return <PageLayout title="Không tải được kết quả" description="Kết quả được lưu trên máy chủ."><SectionCard><div className="flex items-start gap-2 text-sm text-destructive"><AlertCircle className="mt-0.5 size-4" /><p role="alert">{error || "Không tìm thấy kết quả lượt thi."}</p></div><Button variant="outline" className="mt-4" onClick={() => void load()}>Thử lại</Button></SectionCard></PageLayout>;

  const score = attempt.score ?? 0;
  const correct = attempt.correct_count ?? 0;
  const wrong = attempt.total_questions - correct;
  const scorePercent = Math.round(score * 10);
  const duration = attempt.duration_seconds ?? 0;
  const minutes = Math.floor(duration / 60);
  const seconds = duration % 60;

  async function startReview() {
    setStartingReview(true);
    setReviewError("");
    try {
      const review = await createWrongAnswerReview(attemptId);
      await navigate({ to: "/exam/$attemptId", params: { attemptId: review.attempt_id } });
    } catch (cause) {
      setReviewError(extractApiError(cause).message);
    } finally {
      setStartingReview(false);
    }
  }

  return (
    <PageLayout title={attempt.status === "TIMEOUT" ? "Đã hết giờ làm bài" : "Kết quả bài thi"}
      description={attempt.completed_at ? `Hoàn thành ${new Date(attempt.completed_at).toLocaleString("vi-VN")}` : "Kết quả đã được chấm và lưu trên máy chủ."}
      action={<><Button disabled={wrong === 0 || startingReview} onClick={() => void startReview()}>{startingReview ? <LoaderCircle className="animate-spin" /> : null}{wrong === 0 ? "Không có câu sai để ôn" : "Ôn tập câu sai"}</Button><Button asChild variant="outline"><Link to="/attempts">Lịch sử làm bài</Link></Button><Button asChild variant="outline"><Link to="/quizzes"><ArrowLeft /> Danh sách bộ đề</Link></Button></>}>
      <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        <SectionCard><p className="text-xs text-muted-foreground">Điểm số</p><p className="mt-1 text-3xl font-semibold text-ink">{score.toFixed(2)}<span className="text-sm font-normal text-muted-foreground"> / 10</span></p><p className="mt-1 text-xs text-muted-foreground">{scorePercent}%</p></SectionCard>
        <SectionCard><p className="text-xs text-muted-foreground">Số câu đúng</p><p className="mt-1 text-3xl font-semibold text-ink">{correct}<span className="text-sm font-normal text-muted-foreground"> / {attempt.total_questions}</span></p></SectionCard>
        <SectionCard><p className="text-xs text-muted-foreground">Số câu sai hoặc bỏ trống</p><p className="mt-1 text-3xl font-semibold text-ink">{attempt.total_questions - correct}<span className="text-sm font-normal text-muted-foreground"> câu</span></p></SectionCard>
        <SectionCard><p className="text-xs text-muted-foreground">Thời gian làm</p><p className="mt-1 inline-flex items-center gap-2 text-3xl font-semibold text-ink"><Clock3 className="size-6 text-primary" />{minutes}:{seconds.toString().padStart(2, "0")}</p><p className="mt-1 text-xs text-muted-foreground">{attempt.status === "TIMEOUT" ? "Đã tự động nộp khi hết giờ" : "Đã nộp bài"}</p></SectionCard>
      </div>
      {reviewError && <SectionCard><div role="alert" className="flex items-center gap-2 text-sm text-destructive"><AlertCircle className="size-4" />{reviewError}</div></SectionCard>}

      <SectionCard><div className="mb-4"><h2 className="font-semibold text-ink">Xem lại đáp án</h2><p className="mt-1 text-sm text-muted-foreground">Câu hỏi và đáp án được giữ theo snapshot lúc bắt đầu làm bài.</p></div>
        <div className="space-y-4">{attempt.questions.map((question) => {
          const isCorrect = question.selected_option === question.correct_answer;
          return <article key={`${question.order_index}-${question.question_id ?? "removed"}`} className="rounded-2xl border p-4">
            <div className="flex items-start gap-3"><span className={`grid size-8 shrink-0 place-items-center rounded-full ${isCorrect ? "bg-success-soft text-success" : "bg-destructive/10 text-destructive"}`}>{isCorrect ? <Check className="size-4" /> : question.selected_option ? "×" : "–"}</span><div><p className="text-xs font-medium uppercase tracking-wide text-muted-foreground">Câu {question.order_index} · {isCorrect ? "Đúng" : "Sai"}</p><h3 className="mt-1 font-medium leading-6 text-ink"><MathText text={question.question_text} /></h3></div></div>
            <MathFigure figure={question.figure} />
            <div className="mt-4 grid gap-2 sm:grid-cols-2">{(["A", "B", "C", "D"] as const).map((key) => {
              const correctOption = question.correct_answer === key;
              const selected = question.selected_option === key;
              return <div key={key} className={`rounded-xl border px-3 py-2.5 text-sm ${correctOption ? "border-success/40 bg-success-soft text-success" : selected ? "border-destructive/30 bg-destructive/5 text-destructive" : "border-transparent bg-muted/50 text-ink"}`}><span className="mr-2 font-semibold">{key}.</span><MathText text={question.options[key]} />{correctOption && <span className="ml-2 text-xs font-semibold">Đáp án đúng</span>}{selected && !correctOption && <span className="ml-2 text-xs">Bạn đã chọn</span>}</div>;
            })}</div>
            <div className="mt-3 rounded-xl bg-muted/40 p-3"><p className="text-xs font-medium text-muted-foreground">Giải thích</p><p className="mt-1 whitespace-pre-wrap text-sm leading-6 text-ink"><MathText text={question.explanation ?? ""} /></p></div>
          </article>;
        })}</div>
      </SectionCard>
      <div className="flex justify-start"><Button asChild><Link to="/quizzes"><ArrowLeft /> Quay lại bộ đề</Link></Button></div>
    </PageLayout>
  );
}
