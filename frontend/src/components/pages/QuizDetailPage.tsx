import { useCallback, useEffect, useState, type FormEvent, type MouseEvent } from "react";
import { ArrowLeft, BookOpen, Check, Clock3, LoaderCircle, Pencil, Trash2 } from "lucide-react";
import { Link, useNavigate } from "@tanstack/react-router";
import { PageLayout, PageTitle, SectionCard, StatCard } from "@/components/layout/PageLayout";
import { AlertDialog, AlertDialogAction, AlertDialogCancel, AlertDialogContent, AlertDialogDescription, AlertDialogFooter, AlertDialogHeader, AlertDialogTitle } from "@/components/ui/alert-dialog";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { fetchQuiz, updateQuiz, deleteQuiz } from "@/lib/quiz-api";
import { extractApiError } from "@/lib/api-client";
import type { QuizDetail, QuizDifficulty, QuizQuestion } from "@/types/quiz";
import { isDifficulty } from "@/components/pages/QuizGenerationComponents";

const difficultyLabels: Record<QuizDifficulty, string> = {
  EASY: "Dễ",
  MEDIUM: "Trung bình",
  HARD: "Khó",
};
const difficulties: QuizDifficulty[] = ["EASY", "MEDIUM", "HARD"];

export function QuizDetailPage({ quizId }: { quizId: string }) {
  const navigate = useNavigate();
  const [quiz, setQuiz] = useState<QuizDetail | null>(null);
  const [loading, setLoading] = useState(true);
  const [pageError, setPageError] = useState("");
  const [editOpen, setEditOpen] = useState(false);
  const [editBusy, setEditBusy] = useState(false);
  const [editError, setEditError] = useState("");
  const [title, setTitle] = useState("");
  const [difficulty, setDifficulty] = useState<QuizDifficulty>("MEDIUM");
  const [deleteOpen, setDeleteOpen] = useState(false);
  const [deleteBusy, setDeleteBusy] = useState(false);
  const [deleteError, setDeleteError] = useState("");

  const load = useCallback(async () => {
    setLoading(true);
    setPageError("");
    try {
      setQuiz(await fetchQuiz(quizId));
    } catch (cause) {
      setPageError(extractApiError(cause).message);
    } finally {
      setLoading(false);
    }
  }, [quizId]);

  useEffect(() => {
    void load();
  }, [load]);

  function openEdit() {
    if (!quiz) return;
    setTitle(quiz.title);
    setDifficulty(quiz.difficulty);
    setEditError("");
    setEditOpen(true);
  }

  async function saveChanges(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!quiz) return;
    setEditError("");
    setEditBusy(true);
    try {
      setQuiz(await updateQuiz(quiz.id, { title: title.trim(), difficulty }));
      setEditOpen(false);
    } catch (cause) {
      setEditError(extractApiError(cause).message);
    } finally {
      setEditBusy(false);
    }
  }

  async function confirmDelete(event: MouseEvent<HTMLButtonElement>) {
    event.preventDefault();
    if (!quiz) return;
    setDeleteError("");
    setDeleteBusy(true);
    try {
      await deleteQuiz(quiz.id);
      await navigate({ to: "/quizzes" });
    } catch (cause) {
      setDeleteError(extractApiError(cause).message);
      setDeleteBusy(false);
    }
  }

  return (
    <PageLayout
      title={quiz?.title ?? "Chi tiết bộ đề"}
      description={quiz ? quiz.subjectName + " · " + difficultyLabels[quiz.difficulty] : "Thông tin bộ đề và câu hỏi."}
      action={
        <Button asChild variant="outline">
          <Link to="/quizzes"><ArrowLeft /> Quay lại danh sách</Link>
        </Button>
      }
    >
      {pageError && <SectionCard><p role="alert" className="text-sm text-destructive">{pageError}</p><Button variant="outline" className="mt-3" onClick={() => void load()}>Thử lại</Button></SectionCard>}
      {loading ? (
        <SectionCard className="flex items-center justify-center gap-2 py-12 text-sm text-muted-foreground">
          <LoaderCircle className="size-4 animate-spin" /> Đang tải chi tiết bộ đề…
        </SectionCard>
      ) : quiz && !pageError ? (
        <>
          <div className="grid gap-4 sm:grid-cols-3">
            <StatCard label="Câu hỏi" value={String(quiz.questionCount)} note="Trong bộ đề" icon={BookOpen} />
            <StatCard label="Lượt thi" value={String(quiz.attemptCount)} note="Lượt thi thường đã kết thúc" icon={Clock3} tone="info" />
            <StatCard label="Điểm trung bình" value={quiz.averageScore === null ? "—" : quiz.averageScore.toFixed(2)} note="Trên thang điểm 10" icon={Check} tone="success" />
          </div>
          <SectionCard>
            <PageTitle detail={
              <div className="flex gap-2">
                <Button variant="outline" onClick={openEdit}><Pencil /> Sửa đề</Button>
                <Button variant="destructive" onClick={() => { setDeleteError(""); setDeleteOpen(true); }}><Trash2 /> Xóa đề</Button>
              </div>
            }>Thông tin bộ đề</PageTitle>
            <dl className="grid gap-4 border-t pt-4 sm:grid-cols-3">
              <div><dt className="text-xs text-muted-foreground">Môn học</dt><dd className="mt-1 font-medium text-ink">{quiz.subjectName}</dd></div>
              <div><dt className="text-xs text-muted-foreground">Độ khó</dt><dd className="mt-1 font-medium text-ink">{difficultyLabels[quiz.difficulty]}</dd></div>
              <div><dt className="text-xs text-muted-foreground">Ngày tạo</dt><dd className="mt-1 font-medium text-ink">{new Date(quiz.createdAt).toLocaleString("vi-VN")}</dd></div>
            </dl>
          </SectionCard>
          <SectionCard>
            <PageTitle detail={<span className="text-xs text-muted-foreground">{quiz.questions.length} câu hỏi</span>}>Câu hỏi, đáp án và giải thích</PageTitle>
            {quiz.questions.length === 0 ? <p className="py-8 text-center text-sm text-muted-foreground">Bộ đề chưa có câu hỏi.</p> : <div className="space-y-4">{quiz.questions.map((question) => <QuestionCard key={question.id} question={question} />)}</div>}
          </SectionCard>
        </>
      ) : null}

      <Dialog open={editOpen} onOpenChange={(open) => { if (!editBusy) setEditOpen(open); }}>
        <DialogContent>
          <DialogHeader>
            <DialogTitle>Sửa bộ đề</DialogTitle>
            <DialogDescription>Cập nhật tiêu đề và độ khó. Snapshot của các lượt thi không bị thay đổi.</DialogDescription>
          </DialogHeader>
          <form onSubmit={(event) => void saveChanges(event)} className="space-y-4">
            <label className="block space-y-2 text-sm font-medium text-ink">
              Tiêu đề
              <Input required maxLength={200} value={title} onChange={(event) => setTitle(event.target.value)} />
            </label>
            <label className="block space-y-2 text-sm font-medium text-ink">
              Độ khó
              <select className={selectClass} value={difficulty} onChange={(event) => { if (isDifficulty(event.target.value)) setDifficulty(event.target.value); }}>
                {difficulties.map((item) => <option key={item} value={item}>{difficultyLabels[item]}</option>)}
              </select>
            </label>
            {editError && <p role="alert" className="text-sm text-destructive">{editError}</p>}
            <DialogFooter>
              <Button type="button" variant="outline" onClick={() => setEditOpen(false)} disabled={editBusy}>Hủy</Button>
              <Button type="submit" disabled={editBusy || !title.trim()}>
                {editBusy ? <LoaderCircle className="animate-spin" /> : <Check />}
                {editBusy ? "Đang lưu…" : "Lưu thay đổi"}
              </Button>
            </DialogFooter>
          </form>
        </DialogContent>
      </Dialog>

      <AlertDialog open={deleteOpen} onOpenChange={(open) => { if (!deleteBusy) setDeleteOpen(open); }}>
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>Xóa bộ đề này?</AlertDialogTitle>
            <AlertDialogDescription>
              Bộ đề sẽ được ẩn và không thể dùng để tạo lượt thi mới. Snapshot của các lượt thi cũ được giữ nguyên.
            </AlertDialogDescription>
          </AlertDialogHeader>
          {deleteError && <p role="alert" className="text-sm text-destructive">{deleteError}</p>}
          <AlertDialogFooter>
            <AlertDialogCancel disabled={deleteBusy}>Hủy</AlertDialogCancel>
            <AlertDialogAction asChild>
              <Button variant="destructive" disabled={deleteBusy} onClick={(event) => void confirmDelete(event)}>
                {deleteBusy ? <LoaderCircle className="animate-spin" /> : <Trash2 />}
                {deleteBusy ? "Đang xóa…" : "Xóa bộ đề"}
              </Button>
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </PageLayout>
  );
}

function QuestionCard({ question }: { question: QuizQuestion }) {
  return (
    <article className="rounded-2xl border p-4 sm:p-5">
      <p className="text-xs font-medium uppercase tracking-wide text-muted-foreground">Câu {question.order_index}</p>
      <h3 className="mt-2 font-medium leading-6 text-ink">{question.question_text}</h3>
      <div className="mt-4 grid gap-2 sm:grid-cols-2">
        {(["A", "B", "C", "D"] as const).map((key) => {
          const correct = question.correct_answer === key;
          return (
            <div key={key} className={"flex items-start gap-2 rounded-xl px-3 py-2.5 text-sm " + (correct ? "bg-success-soft text-success" : "bg-muted/60 text-ink")}>
              <span className="font-semibold">{key}.</span><span className="flex-1">{question.options[key]}</span>
              {correct && <span className="text-xs font-medium">Đáp án đúng</span>}
            </div>
          );
        })}
      </div>
      <div className="mt-4 grid gap-3 border-t pt-4 sm:grid-cols-2">
        <div><p className="text-xs font-medium text-muted-foreground">Giải thích</p><p className="mt-1 whitespace-pre-wrap text-sm leading-6 text-ink">{question.explanation}</p></div>
        <div><p className="text-xs font-medium text-muted-foreground">Tham chiếu nguồn</p><p className="mt-1 text-sm text-ink">{question.source_reference || "Chưa có tham chiếu nguồn"}</p></div>
      </div>
    </article>
  );
}

const selectClass = "w-full rounded-md border border-input bg-background px-3 py-2 text-sm text-ink shadow-sm focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-ring";
