import {
  ArrowDown,
  ArrowUp,
  Check,
  CheckSquare,
  ExternalLink,
  LoaderCircle,
  Pencil,
  RefreshCw,
  RotateCcw,
  Shuffle,
  Square,
} from "lucide-react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Switch } from "@/components/ui/switch";
import { plainTextToRichHtml, richHtmlToPlainText } from "@/lib/pdf-rich-text";
import type { QuestionFigure } from "@/types/figure";
import type {
  PdfAccentTheme,
  PdfExportMode,
  PdfFontScale,
  PdfHeaderAlign,
  PdfOptionLayout,
} from "@/types/quiz";

export interface DraftQuestion {
  id: string;
  selected: boolean;
  align: PdfHeaderAlign;
  content: string;
  options: Record<"A" | "B" | "C" | "D", string>;
  correctAnswer: "A" | "B" | "C" | "D";
  explanation: string;
  sourceReference: string;
  figure?: QuestionFigure | null;
}

export const OPTION_KEYS = ["A", "B", "C", "D"] as const;

const OPTION_LAYOUT_OPTIONS: { value: PdfOptionLayout; label: string }[] = [
  { value: "AUTO", label: "Tự động" },
  { value: "SINGLE", label: "1 cột" },
  { value: "TWO_COLUMN", label: "2 cột" },
];

const FONT_SCALE_OPTIONS: { value: PdfFontScale; label: string }[] = [
  { value: "SMALL", label: "Nhỏ" },
  { value: "MEDIUM", label: "Vừa" },
  { value: "LARGE", label: "Lớn" },
];

const THEME_OPTIONS: { value: PdfAccentTheme; label: string; swatch: string }[] = [
  { value: "INDIGO", label: "Xanh dương", swatch: "bg-[#1e3a8a]" },
  { value: "EMERALD", label: "Xanh ngọc", swatch: "bg-[#065f46]" },
  { value: "MONOCHROME", label: "Đen trắng", swatch: "bg-[#1f2937]" },
];

const selectClass =
  "w-full rounded-md border border-input bg-background px-3 py-2 text-sm text-ink shadow-sm focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-ring";
const textareaClass =
  "min-h-20 w-full rounded-md border border-input bg-background px-3 py-2 text-sm text-ink shadow-sm focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-ring";

function isAnswerKey(value: string): value is "A" | "B" | "C" | "D" {
  return value === "A" || value === "B" || value === "C" || value === "D";
}

interface LayoutTabPanelProps {
  mode: PdfExportMode;
  title: string;
  subtitle: string;
  subjectName: string;
  durationMinutes: string;
  questionPrefix: string;
  optionLayout: PdfOptionLayout;
  fontScale: PdfFontScale;
  accentTheme: PdfAccentTheme;
  showStudentInfo: boolean;
  showFooter: boolean;
  showExplanation: boolean;
  showSourceReference: boolean;
  showAnswerKeyTable: boolean;
  fileName: string;
  onModeChange: (mode: PdfExportMode) => void;
  onTitleChange: (title: string) => void;
  onSubtitleChange: (subtitle: string) => void;
  onSubjectNameChange: (subjectName: string) => void;
  onDurationChange: (duration: string) => void;
  onQuestionPrefixChange: (prefix: string) => void;
  onResetCustomTexts: () => void;
  onOptionLayoutChange: (layout: PdfOptionLayout) => void;
  onFontScaleChange: (scale: PdfFontScale) => void;
  onAccentThemeChange: (theme: PdfAccentTheme) => void;
  onShowStudentInfoChange: (checked: boolean) => void;
  onShowFooterChange: (checked: boolean) => void;
  onShowExplanationChange: (checked: boolean) => void;
  onShowSourceReferenceChange: (checked: boolean) => void;
  onShowAnswerKeyTableChange: (checked: boolean) => void;
  onFileNameChange: (fileName: string) => void;
}

export function LayoutTabPanel(props: LayoutTabPanelProps) {
  return (
    <div className="space-y-4">
      <section className="space-y-2">
        <p className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">
          Chế độ xuất
        </p>
        <div className="grid grid-cols-2 gap-2">
          <Button
            type="button"
            size="sm"
            variant={props.mode === "blank" ? "default" : "outline"}
            onClick={() => props.onModeChange("blank")}
          >
            {props.mode === "blank" && <Check className="size-3.5" />}
            Đề trắng
          </Button>
          <Button
            type="button"
            size="sm"
            variant={props.mode === "answer" ? "default" : "outline"}
            onClick={() => props.onModeChange("answer")}
          >
            {props.mode === "answer" && <Check className="size-3.5" />}
            Đề kèm đáp án
          </Button>
        </div>
      </section>

      <section className="space-y-3 border-t pt-4">
        <div className="flex items-center justify-between gap-2">
          <p className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">
            Thông tin đầu đề
          </p>
          <Button
            type="button"
            variant="ghost"
            size="sm"
            className="h-7 px-2 text-xs text-muted-foreground"
            onClick={props.onResetCustomTexts}
          >
            <RotateCcw className="size-3" />
            Khôi phục chữ mặc định
          </Button>
        </div>
        <label className="block space-y-1.5 text-sm font-medium text-ink">
          Tiêu đề trên đề
          <Input
            maxLength={200}
            value={richHtmlToPlainText(props.title)}
            onChange={(event) => props.onTitleChange(plainTextToRichHtml(event.target.value))}
            placeholder="Nhập tiêu đề hiển thị trên PDF"
          />
        </label>
        <label className="block space-y-1.5 text-sm font-medium text-ink">
          Phụ đề / Đơn vị (tùy chọn)
          <Input
            maxLength={200}
            value={richHtmlToPlainText(props.subtitle)}
            onChange={(event) => props.onSubtitleChange(plainTextToRichHtml(event.target.value))}
            placeholder="Ví dụ: Trường THPT Chuyên · Học kì I"
          />
        </label>
        <div className="grid grid-cols-[1fr_110px] gap-2.5">
          <label className="block space-y-1.5 text-sm font-medium text-ink">
            Môn học
            <Input
              maxLength={100}
              value={props.subjectName}
              onChange={(event) => props.onSubjectNameChange(event.target.value)}
              placeholder="Tên môn học"
            />
          </label>
          <label className="block space-y-1.5 text-sm font-medium text-ink">
            Thời gian (phút)
            <Input
              type="number"
              min={1}
              max={600}
              value={props.durationMinutes}
              onChange={(event) => props.onDurationChange(event.target.value)}
            />
          </label>
        </div>
        <label className="block space-y-1.5 text-sm font-medium text-ink">
          Nhãn đánh số câu
          <Input
            maxLength={30}
            value={props.questionPrefix}
            onChange={(event) => props.onQuestionPrefixChange(event.target.value)}
            placeholder="Câu (ví dụ: Bài, Question)"
          />
        </label>
      </section>

      <section className="space-y-3 border-t pt-4">
        <p className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">
          Trình bày & in ấn
        </p>
        <div className="space-y-1.5">
          <span className="text-sm font-medium text-ink">Bố cục phương án</span>
          <div className="grid grid-cols-3 gap-1.5">
            {OPTION_LAYOUT_OPTIONS.map((option) => (
              <Button
                key={option.value}
                type="button"
                size="sm"
                variant={props.optionLayout === option.value ? "default" : "outline"}
                onClick={() => props.onOptionLayoutChange(option.value)}
              >
                {option.label}
              </Button>
            ))}
          </div>
        </div>

        <div className="space-y-1.5">
          <span className="text-sm font-medium text-ink">Cỡ chữ</span>
          <div className="grid grid-cols-3 gap-1.5">
            {FONT_SCALE_OPTIONS.map((option) => (
              <Button
                key={option.value}
                type="button"
                size="sm"
                variant={props.fontScale === option.value ? "default" : "outline"}
                onClick={() => props.onFontScaleChange(option.value)}
              >
                {option.label}
              </Button>
            ))}
          </div>
        </div>

        <div className="space-y-1.5">
          <span className="text-sm font-medium text-ink">Tông màu</span>
          <div className="grid grid-cols-3 gap-1.5">
            {THEME_OPTIONS.map((option) => (
              <Button
                key={option.value}
                type="button"
                size="sm"
                variant={props.accentTheme === option.value ? "default" : "outline"}
                onClick={() => props.onAccentThemeChange(option.value)}
                className="gap-1.5 px-2"
              >
                <span className={`size-2.5 shrink-0 rounded-full ${option.swatch}`} />
                <span className="truncate">{option.label}</span>
              </Button>
            ))}
          </div>
        </div>
      </section>

      <section className="space-y-2.5 border-t pt-4">
        <p className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">
          Thành phần hiển thị
        </p>
        <ToggleRow
          id="toggle-student-info"
          label="Hiện dòng họ tên / ngày / điểm"
          checked={props.showStudentInfo}
          onCheckedChange={props.onShowStudentInfoChange}
        />
        <ToggleRow
          id="toggle-footer"
          label="Hiện chân trang & số trang"
          checked={props.showFooter}
          onCheckedChange={props.onShowFooterChange}
        />
        {props.mode === "answer" && (
          <>
            <ToggleRow
              id="toggle-explanation"
              label="Hiện giải thích chi tiết"
              checked={props.showExplanation}
              onCheckedChange={props.onShowExplanationChange}
            />
            <ToggleRow
              id="toggle-source-ref"
              label="Hiện tham chiếu nguồn"
              checked={props.showSourceReference}
              onCheckedChange={props.onShowSourceReferenceChange}
            />
            <ToggleRow
              id="toggle-answer-key"
              label="Hiện bảng đáp án nhanh cuối đề"
              checked={props.showAnswerKeyTable}
              onCheckedChange={props.onShowAnswerKeyTableChange}
            />
          </>
        )}
      </section>

      <section className="space-y-1.5 border-t pt-4">
        <label className="block space-y-1.5 text-sm font-medium text-ink">
          Tên tệp tải về
          <Input
            value={props.fileName}
            onChange={(event) => props.onFileNameChange(event.target.value)}
            placeholder="ten-file.pdf"
          />
        </label>
        <p className="text-xs text-muted-foreground">
          Tự động thêm đuôi <code className="rounded bg-muted px-1">.pdf</code> nếu chưa có.
        </p>
      </section>
    </div>
  );
}

interface QuestionsTabPanelProps {
  draftQuestions: DraftQuestion[];
  expandedQuestionId: string | null;
  onToggleSelectAll: () => void;
  onShuffle: () => void;
  onReset: () => void;
  onMoveQuestion: (index: number, direction: -1 | 1) => void;
  onToggleExpand: (id: string) => void;
  onPatchQuestion: (id: string, patch: Partial<DraftQuestion>) => void;
  onPatchOption: (id: string, key: "A" | "B" | "C" | "D", value: string) => void;
}

export function QuestionsTabPanel({
  draftQuestions,
  expandedQuestionId,
  onToggleSelectAll,
  onShuffle,
  onReset,
  onMoveQuestion,
  onToggleExpand,
  onPatchQuestion,
  onPatchOption,
}: QuestionsTabPanelProps) {
  const allSelected = draftQuestions.length > 0 && draftQuestions.every((item) => item.selected);

  return (
    <>
      <div className="shrink-0 space-y-2 border-b bg-muted/20 p-3">
        <p className="text-xs text-muted-foreground">
          Thay đổi ở đây chỉ áp dụng cho bản PDF xuất ra, không ảnh hưởng bộ đề gốc.
        </p>
        <div className="flex flex-wrap gap-1.5">
          <Button type="button" size="sm" variant="outline" onClick={onToggleSelectAll}>
            {allSelected ? <Square className="size-3.5" /> : <CheckSquare className="size-3.5" />}
            {allSelected ? "Bỏ chọn" : "Chọn tất cả"}
          </Button>
          <Button type="button" size="sm" variant="outline" onClick={onShuffle}>
            <Shuffle className="size-3.5" />
            Trộn câu
          </Button>
          <Button type="button" size="sm" variant="outline" onClick={onReset}>
            <RotateCcw className="size-3.5" />
            Khôi phục gốc
          </Button>
        </div>
      </div>

      <div className="min-h-0 flex-1 space-y-2.5 overflow-y-auto p-3">
        {draftQuestions.map((question, index) => {
          const isExpanded = expandedQuestionId === question.id;
          const displayOrder = question.selected
            ? draftQuestions.slice(0, index + 1).filter((item) => item.selected).length
            : null;
          return (
            <div
              key={question.id}
              className={`rounded-xl border transition-colors ${
                question.selected ? "bg-card" : "bg-muted/30 opacity-75"
              }`}
            >
              <div className="flex items-start gap-2 p-2.5">
                <input
                  type="checkbox"
                  aria-label={`Chọn câu ${index + 1}`}
                  checked={question.selected}
                  onChange={(event) => onPatchQuestion(question.id, { selected: event.target.checked })}
                  className="mt-1 size-4 shrink-0 cursor-pointer accent-primary"
                />
                <div className="min-w-0 flex-1">
                  <p className="text-xs font-semibold text-primary">
                    {displayOrder !== null ? `Câu ${displayOrder}` : `Đã ẩn (gốc ${index + 1})`}
                  </p>
                  <p className="mt-0.5 line-clamp-2 text-xs leading-5 text-ink">
                    {richHtmlToPlainText(question.content).trim() || "Chưa có nội dung câu hỏi"}
                  </p>
                </div>
                <div className="flex shrink-0 items-center gap-0.5">
                  <Button
                    type="button"
                    variant="ghost"
                    size="icon"
                    className="size-7"
                    aria-label={`Di chuyển câu ${index + 1} lên`}
                    disabled={index === 0}
                    onClick={() => onMoveQuestion(index, -1)}
                  >
                    <ArrowUp className="size-3.5" />
                  </Button>
                  <Button
                    type="button"
                    variant="ghost"
                    size="icon"
                    className="size-7"
                    aria-label={`Di chuyển câu ${index + 1} xuống`}
                    disabled={index === draftQuestions.length - 1}
                    onClick={() => onMoveQuestion(index, 1)}
                  >
                    <ArrowDown className="size-3.5" />
                  </Button>
                  <Button
                    type="button"
                    variant={isExpanded ? "secondary" : "ghost"}
                    size="icon"
                    className="size-7"
                    aria-label={`Chỉnh sửa câu ${index + 1}`}
                    onClick={() => onToggleExpand(question.id)}
                  >
                    <Pencil className="size-3.5" />
                  </Button>
                </div>
              </div>

              {isExpanded && (
                <div className="space-y-3 border-t bg-muted/20 p-3">
                  <label className="block space-y-1 text-xs font-medium text-ink">
                    Nội dung câu hỏi
                    <textarea
                      className={textareaClass}
                      maxLength={10000}
                      value={richHtmlToPlainText(question.content)}
                      onChange={(event) =>
                        onPatchQuestion(question.id, { content: plainTextToRichHtml(event.target.value) })
                      }
                    />
                  </label>
                  <div className="grid gap-2">
                    {OPTION_KEYS.map((key) => (
                      <label key={key} className="block space-y-1 text-xs font-medium text-ink">
                        Phương án {key}
                        <Input
                          maxLength={2000}
                          value={richHtmlToPlainText(question.options[key])}
                          onChange={(event) =>
                            onPatchOption(question.id, key, plainTextToRichHtml(event.target.value))
                          }
                        />
                      </label>
                    ))}
                  </div>
                  <label className="block space-y-1 text-xs font-medium text-ink">
                    Đáp án đúng
                    <select
                      className={selectClass}
                      value={question.correctAnswer}
                      onChange={(event) => {
                        if (isAnswerKey(event.target.value)) {
                          onPatchQuestion(question.id, { correctAnswer: event.target.value });
                        }
                      }}
                    >
                      {OPTION_KEYS.map((key) => (
                        <option key={key} value={key}>
                          {key}
                        </option>
                      ))}
                    </select>
                  </label>
                  <label className="block space-y-1 text-xs font-medium text-ink">
                    Giải thích
                    <textarea
                      className={textareaClass}
                      maxLength={10000}
                      value={richHtmlToPlainText(question.explanation)}
                      onChange={(event) =>
                        onPatchQuestion(question.id, {
                          explanation: plainTextToRichHtml(event.target.value),
                        })
                      }
                    />
                  </label>
                  <label className="block space-y-1 text-xs font-medium text-ink">
                    Tham chiếu nguồn
                    <Input
                      maxLength={2000}
                      value={richHtmlToPlainText(question.sourceReference)}
                      onChange={(event) =>
                        onPatchQuestion(question.id, {
                          sourceReference: plainTextToRichHtml(event.target.value),
                        })
                      }
                      placeholder="Ví dụ: SGK trang 42"
                    />
                  </label>
                </div>
              )}
            </div>
          );
        })}
      </div>
    </>
  );
}

function ToggleRow({
  id,
  label,
  checked,
  onCheckedChange,
}: {
  id: string;
  label: string;
  checked: boolean;
  onCheckedChange: (checked: boolean) => void;
}) {
  return (
    <div className="flex items-center justify-between gap-3">
      <label htmlFor={id} className="cursor-pointer text-sm text-ink">
        {label}
      </label>
      <Switch id={id} checked={checked} onCheckedChange={onCheckedChange} />
    </div>
  );
}

export function RealPdfPreviewPane({
  previewUrl,
  previewLoading,
  previewError,
  validationError,
  onRetry,
}: {
  previewUrl: string | null;
  previewLoading: boolean;
  previewError: string;
  validationError: string;
  onRetry: () => void;
}) {
  if (previewError && !previewUrl) {
    return (
      <div className="flex h-full flex-col items-center justify-center gap-3 p-6 text-center">
        <p role="alert" className="max-w-md text-sm text-destructive">
          {previewError}
        </p>
        {!validationError && (
          <Button type="button" variant="outline" size="sm" onClick={onRetry}>
            <RefreshCw className="size-3.5" />
            Thử lại
          </Button>
        )}
      </div>
    );
  }
  if (!previewUrl && previewLoading) {
    return (
      <div className="flex h-full flex-col items-center justify-center gap-2 text-sm text-muted-foreground">
        <LoaderCircle className="size-6 animate-spin text-primary" />
        <span>Đang dựng bản xem trước PDF…</span>
      </div>
    );
  }
  if (!previewUrl) {
    return null;
  }
  return (
    <>
      <object
        title="Xem trước file PDF"
        data={`${previewUrl}#toolbar=1&navpanes=0&view=FitH`}
        type="application/pdf"
        className="h-full w-full bg-white"
      >
        <div className="flex h-full flex-col items-center justify-center gap-3 p-6 text-center text-sm text-muted-foreground">
          <p>Trình duyệt không hỗ trợ xem trực tiếp tệp PDF trong khung này.</p>
          <Button
            type="button"
            size="sm"
            variant="outline"
            onClick={() => window.open(previewUrl, "_blank", "noopener,noreferrer")}
          >
            <ExternalLink className="size-3.5" />
            Mở PDF trong tab mới
          </Button>
        </div>
      </object>
      {previewLoading && (
        <div className="pointer-events-none absolute right-4 top-4 flex items-center gap-1.5 rounded-full border bg-background/95 px-3 py-1.5 text-xs font-medium text-ink shadow-sm">
          <LoaderCircle className="size-3.5 animate-spin text-primary" />
          Đang cập nhật…
        </div>
      )}
    </>
  );
}
