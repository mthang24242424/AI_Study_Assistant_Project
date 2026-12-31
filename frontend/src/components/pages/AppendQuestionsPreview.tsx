import { ArrowLeft, Check, ChevronLeft, ChevronRight, LoaderCircle, Trash2 } from "lucide-react";
import { Button } from "@/components/ui/button";
import { DialogFooter } from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { MathFigure } from "@/components/ui/MathFigure";
import { hasMathMarkup, MathText } from "@/components/ui/MathText";
import { Textarea } from "@/components/ui/textarea";
import { OPTION_KEYS } from "@/components/pages/QuizGenerationComponents";
import type { GeneratedQuestion } from "@/types/quiz-generation";

export function AppendQuestionsPreview({
  questions,
  generatedCount,
  requestedCount,
  currentPage,
  onCurrentPageChange,
  trimmedNotice,
  saving,
  onUpdateQuestion,
  onUpdateOption,
  onDeleteQuestion,
  onBack,
  onConfirm,
}: {
  questions: GeneratedQuestion[];
  generatedCount: number;
  requestedCount: number;
  currentPage: number;
  onCurrentPageChange: (page: number) => void;
  trimmedNotice: string;
  saving: boolean;
  onUpdateQuestion: (index: number, patch: Partial<GeneratedQuestion>) => void;
  onUpdateOption: (index: number, key: (typeof OPTION_KEYS)[number], value: string) => void;
  onDeleteQuestion: (index: number) => void;
  onBack: () => void;
  onConfirm: () => void;
}) {
  const safePage = Math.min(currentPage, Math.max(0, questions.length - 1));
  const currentQuestion = questions[safePage];

  return (
    <div className="space-y-4">
      {trimmedNotice && (
        <p role="status" className="rounded-xl bg-accent/50 p-3 text-xs text-ink">
          {trimmedNotice}
        </p>
      )}
      {generatedCount < requestedCount && (
        <p role="status" className="rounded-xl bg-warning-soft p-3 text-xs text-warning">
          AI tạo được {generatedCount}/{requestedCount} câu mới không trùng lặp.
        </p>
      )}

      {questions.length === 0 ? (
        <p className="py-6 text-center text-sm text-muted-foreground">
          Không còn câu hỏi nào trong bản xem trước. Hãy quay lại để tạo lại.
        </p>
      ) : (
        <>
          <div className="flex max-h-32 flex-wrap gap-1.5 overflow-y-auto pr-1">
            {questions.map((_, index) => (
              <button
                key={index}
                type="button"
                onClick={() => onCurrentPageChange(index)}
                aria-label={`Xem câu bổ sung ${index + 1}`}
                className={`grid size-8 shrink-0 place-items-center rounded-lg text-xs font-semibold transition ${
                  safePage === index
                    ? "bg-primary text-primary-foreground"
                    : "bg-muted text-ink hover:bg-accent"
                }`}
              >
                {index + 1}
              </button>
            ))}
          </div>

          {currentQuestion && (
            <div className="space-y-3 rounded-2xl border p-4">
              <div className="flex items-center justify-between gap-2">
                <span className="text-sm font-semibold text-ink">
                  Câu mới {safePage + 1} / {questions.length}
                </span>
                <Button
                  type="button"
                  variant="ghost"
                  size="sm"
                  className="text-destructive"
                  onClick={() => onDeleteQuestion(safePage)}
                >
                  <Trash2 className="size-4" /> Xóa câu
                </Button>
              </div>
              <label className="block space-y-1.5 text-sm font-medium text-ink">
                Nội dung câu hỏi
                <Textarea
                  rows={2}
                  value={currentQuestion.question_text}
                  onChange={(event) =>
                    onUpdateQuestion(safePage, { question_text: event.target.value })
                  }
                />
              </label>
              {(currentQuestion.figure || hasMathMarkup(currentQuestion.question_text)) && (
                <div className="rounded-xl border border-dashed bg-muted/20 p-2.5 text-sm text-ink">
                  <MathText
                    text={currentQuestion.question_text}
                    className="whitespace-pre-wrap leading-6"
                  />
                  <MathFigure figure={currentQuestion.figure ?? null} />
                </div>
              )}
              <div className="grid gap-2 sm:grid-cols-2">
                {OPTION_KEYS.map((key) => {
                  const optionValue = currentQuestion.options[key] ?? "";
                  return (
                    <div
                      key={key}
                      className={`space-y-1.5 rounded-lg border p-2 ${
                        currentQuestion.correct_answer === key
                          ? "border-success bg-success-soft/50"
                          : "border-border"
                      }`}
                    >
                      <label className="flex items-center gap-2">
                        <input
                          type="radio"
                          name={`append-correct-${safePage}`}
                          checked={currentQuestion.correct_answer === key}
                          onChange={() => onUpdateQuestion(safePage, { correct_answer: key })}
                          aria-label={`Đặt ${key} là đáp án đúng`}
                        />
                        <span className="text-xs font-semibold">{key}</span>
                        <Input
                          value={optionValue}
                          onChange={(event) => onUpdateOption(safePage, key, event.target.value)}
                        />
                      </label>
                      {hasMathMarkup(optionValue) && (
                        <div className="rounded-md bg-card/80 px-2 py-1 text-xs text-ink">
                          <MathText text={optionValue} />
                        </div>
                      )}
                    </div>
                  );
                })}
              </div>
              <div className="grid gap-3 sm:grid-cols-2">
                <div className="space-y-1.5">
                  <label className="block space-y-1.5 text-sm font-medium text-ink">
                    Giải thích
                    <Textarea
                      rows={2}
                      value={currentQuestion.explanation}
                      onChange={(event) =>
                        onUpdateQuestion(safePage, { explanation: event.target.value })
                      }
                    />
                  </label>
                  {hasMathMarkup(currentQuestion.explanation) && (
                    <div className="rounded-lg border border-dashed bg-muted/20 p-2 text-xs leading-5 text-ink">
                      <MathText text={currentQuestion.explanation} className="whitespace-pre-wrap" />
                    </div>
                  )}
                </div>
                <label className="block space-y-1.5 text-sm font-medium text-ink">
                  Tham chiếu nguồn
                  <Textarea
                    rows={2}
                    value={currentQuestion.source_reference ?? ""}
                    onChange={(event) =>
                      onUpdateQuestion(safePage, {
                        source_reference: event.target.value || null,
                      })
                    }
                  />
                </label>
              </div>
              <div className="flex items-center justify-between pt-1">
                <Button
                  type="button"
                  variant="outline"
                  size="sm"
                  disabled={safePage === 0}
                  onClick={() => onCurrentPageChange(safePage - 1)}
                >
                  <ChevronLeft /> Trước
                </Button>
                <Button
                  type="button"
                  variant="outline"
                  size="sm"
                  disabled={safePage === questions.length - 1}
                  onClick={() => onCurrentPageChange(safePage + 1)}
                >
                  Tiếp <ChevronRight />
                </Button>
              </div>
            </div>
          )}
        </>
      )}

      <DialogFooter>
        <Button type="button" variant="outline" disabled={saving} onClick={onBack}>
          <ArrowLeft /> Quay lại cấu hình
        </Button>
        <Button
          type="button"
          disabled={saving || questions.length === 0}
          onClick={onConfirm}
        >
          {saving ? <LoaderCircle className="animate-spin" /> : <Check />}
          {saving ? "Đang thêm…" : `Thêm ${questions.length} câu vào bộ đề`}
        </Button>
      </DialogFooter>
    </div>
  );
}
