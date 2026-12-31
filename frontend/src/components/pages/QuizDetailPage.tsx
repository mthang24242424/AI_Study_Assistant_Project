import { useCallback, useEffect, useState, type FormEvent, type MouseEvent } from "react";
import { ArrowLeft, BookOpen, Check, Clock3, Copy, Download, GraduationCap, LoaderCircle, Pencil, Sparkles, Trash2 } from "lucide-react";
import { Link, useNavigate } from "@tanstack/react-router";
import { PageLayout, PageTitle, SectionCard, StatCard } from "@/components/layout/PageLayout";
import { AlertDialog, AlertDialogAction, AlertDialogCancel, AlertDialogContent, AlertDialogDescription, AlertDialogFooter, AlertDialogHeader, AlertDialogTitle } from "@/components/ui/alert-dialog";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { MathFigure } from "@/components/ui/MathFigure";
import { hasMathMarkup, MathText } from "@/components/ui/MathText";
import { fetchQuiz, updateQuiz, deleteQuiz, duplicateQuiz, updateQuestion, deleteQuestion } from "@/lib/quiz-api";
import { extractApiError } from "@/lib/api-client";
import type { PdfExportMode, QuizDetail, QuizDifficulty, QuizQuestion, QuizQuestionUpdatePayload } from "@/types/quiz";
import { isDifficulty } from "@/components/pages/QuizGenerationComponents";
import { AppendQuestionsDialog } from "@/components/pages/AppendQuestionsDialog";
import { PdfExportDialog } from "@/components/pages/PdfExportDialog";
import { startAttempt } from "@/lib/attempt-api";
import { MAX_QUIZ_TOTAL_QUESTIONS } from "@/lib/study-preferences";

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
  const [questionToEdit, setQuestionToEdit] = useState<QuizQuestion | null>(null);
  const [questionToDelete, setQuestionToDelete] = useState<QuizQuestion | null>(null);
  const [questionBusy, setQuestionBusy] = useState(false);
  const [questionError, setQuestionError] = useState("");
  const [questionDraft, setQuestionDraft] = useState<QuizQuestionUpdatePayload | null>(null);
  const [startBusy, setStartBusy] = useState(false);
  const [startError, setStartError] = useState("");
  const [shuffleQuestions, setShuffleQuestions] = useState(false);
  const [duplicating, setDuplicating] = useState(false);
  const [duplicateError, setDuplicateError] = useState("");
  const [pdfDialogMode, setPdfDialogMode] = useState<PdfExportMode | null>(null);
  const [appendOpen, setAppendOpen] = useState(false);
  const [appendSuccessNotice, setAppendSuccessNotice] = useState("");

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

  async function beginAttempt() {
    if (!quiz) return;
    setStartBusy(true);
    setStartError("");
    try {
      const attempt = await startAttempt(quiz.id, shuffleQuestions);
      await navigate({ to: "/exam/$attemptId", params: { attemptId: attempt.attempt_id } });
    } catch (cause) {
      setStartError(extractApiError(cause).message);
    } finally {
      setStartBusy(false);
    }
  }

  async function duplicateCurrentQuiz() {
    if (!quiz) return;
    setDuplicating(true);
    setDuplicateError("");
    try {
      const duplicate = await duplicateQuiz(quiz.id);
      await navigate({ to: "/quizzes/$id", params: { id: duplicate.id } });
    } catch (cause) {
      setDuplicateError(extractApiError(cause).message);
    } finally {
      setDuplicating(false);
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

  function editQuestion(question: QuizQuestion) {
    setQuestionError("");
    setQuestionDraft({ question_text: question.question_text, options: { ...question.options }, correct_answer: question.correct_answer, explanation: question.explanation, source_reference: question.source_reference });
    setQuestionToEdit(question);
  }

  async function saveQuestion(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!questionToEdit || !questionDraft || !quiz) return;
    setQuestionBusy(true);
    setQuestionError("");
    try {
      const updated = await updateQuestion(questionToEdit.id, questionDraft);
      setQuiz({ ...quiz, questions: quiz.questions.map((item) => item.id === updated.id ? updated : item) });
      setQuestionToEdit(null);
    } catch (cause) {
      setQuestionError(extractApiError(cause).message);
    } finally {
      setQuestionBusy(false);
    }
  }

  async function confirmQuestionDelete(event: MouseEvent<HTMLButtonElement>) {
    event.preventDefault();
    if (!questionToDelete || !quiz) return;
    setQuestionBusy(true);
    setQuestionError("");
    try {
      await deleteQuestion(questionToDelete.id);
      setQuiz({ ...quiz, questionCount: quiz.questionCount - 1, questions: quiz.questions.filter((item) => item.id !== questionToDelete.id) });
      setQuestionToDelete(null);
    } catch (cause) {
      setQuestionError(extractApiError(cause).message);
    } finally {
      setQuestionBusy(false);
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
            <StatCard label="Lượt thi" value={String(quiz.attemptCount)} note="Lượt thi đã chấm" icon={Clock3} tone="info" />
            <StatCard label="Điểm trung bình" value={quiz.averageScore === null ? "—" : quiz.averageScore.toFixed(2)} note="Trên thang điểm 10" icon={Check} tone="success" />
          </div>
          <SectionCard>
            <PageTitle detail={
              <div className="flex flex-wrap gap-2">
                <Button onClick={() => void beginAttempt()} disabled={startBusy || quiz.questions.length === 0}>{startBusy ? <LoaderCircle className="animate-spin" /> : <GraduationCap />} Làm bài</Button>
                <label className="flex items-center gap-2 rounded-lg border px-3 py-2 text-sm text-ink">
                  <input
                    type="checkbox"
                    aria-label="Trộn thứ tự câu hỏi"
                    checked={shuffleQuestions}
                    onChange={(event) => setShuffleQuestions(event.target.checked)}
                  />
                  Trộn thứ tự câu hỏi
                </label>
                <Button variant="outline" onClick={() => void duplicateCurrentQuiz()} disabled={duplicating}>
                  {duplicating ? <LoaderCircle className="animate-spin" /> : <Copy />}
                  {duplicating ? "Đang sao chép…" : "Sao chép đề"}
                </Button>
                <Button
                  variant="outline"
                  onClick={() => {
                    setAppendSuccessNotice("");
                    setAppendOpen(true);
                  }}
                  disabled={quiz.questionCount >= MAX_QUIZ_TOTAL_QUESTIONS}
                >
                  <Sparkles /> Sinh thêm câu (AI)
                </Button>
                <Button variant="outline" onClick={() => setPdfDialogMode("blank")} disabled={quiz.questions.length === 0}><Download /> Đề trắng PDF</Button>
                <Button variant="outline" onClick={() => setPdfDialogMode("answer")} disabled={quiz.questions.length === 0}><Download /> Kèm đáp án PDF</Button>
                <Button variant="outline" onClick={openEdit}><Pencil /> Sửa đề</Button>
                <Button variant="destructive" onClick={() => { setDeleteError(""); setDeleteOpen(true); }}><Trash2 /> Xóa đề</Button>
              </div>
            }>Thông tin bộ đề</PageTitle>
            <dl className="grid gap-4 border-t pt-4 sm:grid-cols-3">
              <div><dt className="text-xs text-muted-foreground">Môn học</dt><dd className="mt-1 font-medium text-ink">{quiz.subjectName}</dd></div>
              <div><dt className="text-xs text-muted-foreground">Độ khó</dt><dd className="mt-1 font-medium text-ink">{difficultyLabels[quiz.difficulty]}</dd></div>
              <div><dt className="text-xs text-muted-foreground">Ngày tạo</dt><dd className="mt-1 font-medium text-ink">{new Date(quiz.createdAt).toLocaleString("vi-VN")}</dd></div>
            </dl>
            {startError && <p role="alert" className="mt-4 text-sm text-destructive">{startError}</p>}
            {duplicateError && <p role="alert" className="mt-2 text-sm text-destructive">{duplicateError}</p>}
            {appendSuccessNotice && (
              <p role="status" className="mt-4 rounded-xl bg-success-soft p-3 text-sm text-success">
                {appendSuccessNotice}
              </p>
            )}
          </SectionCard>
          <SectionCard>
            <PageTitle detail={<span className="text-xs text-muted-foreground">{quiz.questions.length} câu hỏi</span>}>Câu hỏi, đáp án và giải thích</PageTitle>
            {quiz.questions.length === 0 ? <p className="py-8 text-center text-sm text-muted-foreground">Bộ đề chưa có câu hỏi.</p> : <div className="space-y-4">{quiz.questions.map((question) => <QuestionCard key={question.id} question={question} onEdit={() => editQuestion(question)} onDelete={() => { setQuestionError(""); setQuestionToDelete(question); }} />)}</div>}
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

      <Dialog open={questionToEdit !== null} onOpenChange={(open) => { if (!open && !questionBusy) setQuestionToEdit(null); }}>
        <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-2xl">
          <DialogHeader><DialogTitle>Sửa câu hỏi</DialogTitle><DialogDescription>Nội dung đã chụp trong các lượt thi trước được giữ nguyên.</DialogDescription></DialogHeader>
          {questionDraft && <form onSubmit={(event) => void saveQuestion(event)} className="space-y-4">
            <div className="space-y-2">
              <label className="block space-y-2 text-sm font-medium text-ink">Nội dung câu hỏi<textarea required maxLength={10000} className={textareaClass} value={questionDraft.question_text} onChange={(event) => setQuestionDraft({ ...questionDraft, question_text: event.target.value })} /></label>
              {hasMathMarkup(questionDraft.question_text) && <div className="rounded-xl border border-dashed bg-muted/20 p-2.5 text-sm text-ink"><MathText text={questionDraft.question_text} className="whitespace-pre-wrap leading-6" /></div>}
            </div>
            <div className="grid gap-3 sm:grid-cols-2">{(["A", "B", "C", "D"] as const).map((key) => <div key={key} className="space-y-1.5"><label className="block space-y-2 text-sm font-medium text-ink">Lựa chọn {key}<Input required maxLength={2000} value={questionDraft.options[key]} onChange={(event) => setQuestionDraft({ ...questionDraft, options: { ...questionDraft.options, [key]: event.target.value } })} /></label>{hasMathMarkup(questionDraft.options[key]) && <div className="rounded-lg bg-muted/30 px-2.5 py-1 text-xs text-ink"><MathText text={questionDraft.options[key]} /></div>}</div>)}</div>
            <label className="block space-y-2 text-sm font-medium text-ink">Đáp án đúng<select className={selectClass} value={questionDraft.correct_answer} onChange={(event) => { if (isAnswerOption(event.target.value)) setQuestionDraft({ ...questionDraft, correct_answer: event.target.value }); }}><option value="A">A</option><option value="B">B</option><option value="C">C</option><option value="D">D</option></select></label>
            <div className="space-y-2">
              <label className="block space-y-2 text-sm font-medium text-ink">Giải thích<textarea required maxLength={10000} className={textareaClass} value={questionDraft.explanation} onChange={(event) => setQuestionDraft({ ...questionDraft, explanation: event.target.value })} /></label>
              {hasMathMarkup(questionDraft.explanation) && <div className="rounded-xl border border-dashed bg-muted/20 p-2.5 text-sm text-ink"><MathText text={questionDraft.explanation} className="whitespace-pre-wrap leading-6" /></div>}
            </div>
            <label className="block space-y-2 text-sm font-medium text-ink">Tham chiếu nguồn<Input maxLength={2000} value={questionDraft.source_reference ?? ""} onChange={(event) => setQuestionDraft({ ...questionDraft, source_reference: event.target.value || null })} /></label>
            {questionError && <p role="alert" className="text-sm text-destructive">{questionError}</p>}
            <DialogFooter><Button type="button" variant="outline" onClick={() => setQuestionToEdit(null)} disabled={questionBusy}>Hủy</Button><Button type="submit" disabled={questionBusy || !questionDraft.question_text.trim() || !questionDraft.explanation.trim() || (["A", "B", "C", "D"] as const).some((key) => !questionDraft.options[key].trim())}>{questionBusy ? <LoaderCircle className="animate-spin" /> : <Check />}Lưu câu hỏi</Button></DialogFooter>
          </form>}
        </DialogContent>
      </Dialog>

      <AlertDialog open={questionToDelete !== null} onOpenChange={(open) => { if (!open && !questionBusy) setQuestionToDelete(null); }}>
        <AlertDialogContent><AlertDialogHeader><AlertDialogTitle>Xóa câu hỏi này?</AlertDialogTitle><AlertDialogDescription>Các lượt thi cũ vẫn giữ nguyên nội dung và đáp án đã chụp. Bộ đề phải còn ít nhất một câu hỏi.</AlertDialogDescription></AlertDialogHeader>
          {questionError && <p role="alert" className="text-sm text-destructive">{questionError}</p>}
          <AlertDialogFooter><AlertDialogCancel disabled={questionBusy}>Hủy</AlertDialogCancel><AlertDialogAction asChild><Button variant="destructive" disabled={questionBusy} onClick={(event) => void confirmQuestionDelete(event)}>{questionBusy ? <LoaderCircle className="animate-spin" /> : <Trash2 />}Xóa câu hỏi</Button></AlertDialogAction></AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>

      {quiz && (
        <AppendQuestionsDialog
          quiz={quiz}
          open={appendOpen}
          onOpenChange={setAppendOpen}
          onAppended={(updated, addedCount) => {
            setQuiz(updated);
            setAppendOpen(false);
            setAppendSuccessNotice(
              `Đã thêm ${addedCount} câu hỏi mới vào bộ đề (tổng ${updated.questionCount} câu).`,
            );
          }}
        />
      )}

      {quiz && (
        <PdfExportDialog
          quiz={quiz}
          initialMode={pdfDialogMode ?? "blank"}
          open={pdfDialogMode !== null}
          onOpenChange={(open) => {
            if (!open) setPdfDialogMode(null);
          }}
        />
      )}
    </PageLayout>
  );
}

function QuestionCard({ question, onEdit, onDelete }: { question: QuizQuestion; onEdit: () => void; onDelete: () => void }) {
  return (
    <article className="rounded-2xl border p-4 sm:p-5">
      <div className="flex items-center justify-between gap-2"><p className="text-xs font-medium uppercase tracking-wide text-muted-foreground">Câu {question.order_index}</p><div className="flex gap-1"><Button variant="ghost" size="sm" onClick={onEdit}><Pencil /> Sửa</Button><Button variant="ghost" size="sm" className="text-destructive" onClick={onDelete}><Trash2 /> Xóa</Button></div></div>
      <h3 className="mt-2 font-medium leading-6 text-ink"><MathText text={question.question_text} /></h3>
      <MathFigure figure={question.figure ?? null} />
      <div className="mt-4 grid gap-2 sm:grid-cols-2">
        {(["A", "B", "C", "D"] as const).map((key) => {
          const correct = question.correct_answer === key;
          return (
            <div key={key} className={"flex items-start gap-2 rounded-xl px-3 py-2.5 text-sm " + (correct ? "bg-success-soft text-success" : "bg-muted/60 text-ink")}>
              <span className="font-semibold">{key}.</span><span className="flex-1"><MathText text={question.options[key]} /></span>
              {correct && <span className="text-xs font-medium">Đáp án đúng</span>}
            </div>
          );
        })}
      </div>
      <div className="mt-4 grid gap-3 border-t pt-4 sm:grid-cols-2">
        <div><p className="text-xs font-medium text-muted-foreground">Giải thích</p><p className="mt-1 whitespace-pre-wrap text-sm leading-6 text-ink"><MathText text={question.explanation} /></p></div>
        <div><p className="text-xs font-medium text-muted-foreground">Tham chiếu nguồn</p><p className="mt-1 text-sm text-ink">{question.source_reference || "Chưa có tham chiếu nguồn"}</p></div>
      </div>
    </article>
  );
}

const selectClass = "w-full rounded-md border border-input bg-background px-3 py-2 text-sm text-ink shadow-sm focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-ring";
const textareaClass = "min-h-24 w-full rounded-md border border-input bg-background px-3 py-2 text-sm text-ink shadow-sm focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-ring";
function isAnswerOption(value: string): value is QuizQuestion["correct_answer"] {
  return value === "A" || value === "B" || value === "C" || value === "D";
}
