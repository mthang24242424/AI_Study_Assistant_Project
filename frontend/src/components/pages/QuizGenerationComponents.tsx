import type { ChangeEvent, Dispatch, DragEvent, RefObject, ReactNode, SetStateAction } from "react";
import { AlertCircle, BookOpen, Check, FileText, LoaderCircle, Sparkles, Upload } from "lucide-react";
import { Link } from "@tanstack/react-router";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Textarea } from "@/components/ui/textarea";
import { SectionCard } from "@/components/layout/PageLayout";
import { formatFileSize } from "@/lib/document-helpers";
import { extractApiError } from "@/lib/api-client";
import type { SubjectDetectionResult } from "@/lib/subject-detect";
import type { StudyDocument } from "@/types/document";
import type { Subject } from "@/types/subject";
import type { QuizDifficulty } from "@/types/quiz-generation";

export type QuizSourceMode = "upload" | "document" | "text";
const MAX_SOURCE_CHARS = 15_000;

export const OPTION_KEYS = ["A", "B", "C", "D"] as const;
export const DIFFICULTIES: { value: QuizDifficulty; label: string }[] = [
  { value: "EASY", label: "Dễ" },
  { value: "MEDIUM", label: "Trung bình" },
  { value: "HARD", label: "Khó" },
];
export const selectClass =
  "w-full rounded-md border border-input bg-background px-3 py-2 text-sm text-ink shadow-sm focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-ring disabled:cursor-not-allowed disabled:opacity-50";

export function isDifficulty(value: string): value is QuizDifficulty {
  return DIFFICULTIES.some((item) => item.value === value);
}

export function parseQuestionCount(value: string): 5 | 10 | 15 {
  if (value === "10") return 10;
  if (value === "15") return 15;
  return 5;
}

export function StepHeading({
  step,
  title,
  detail,
}: {
  step: string;
  title: string;
  detail: string;
}) {
  return (
    <div className="mb-5 flex items-center gap-3">
      <span className="grid size-9 place-items-center rounded-xl bg-primary text-sm font-semibold text-primary-foreground">
        {step}
      </span>
      <div>
        <h2 className="font-semibold text-ink">{title}</h2>
        <p className="text-xs text-muted-foreground">{detail}</p>
      </div>
    </div>
  );
}

export function SourceCard({
  active,
  icon,
  title,
  description,
  onClick,
}: {
  active: boolean;
  icon: ReactNode;
  title: string;
  description: string;
  onClick: () => void;
}) {
  return (
    <button
      type="button"
      onClick={onClick}
      aria-pressed={active}
      className={
        "flex cursor-pointer items-start gap-3 rounded-2xl border-2 p-4 text-left transition " +
        (active
          ? "border-primary bg-accent/40"
          : "border-border hover:border-primary/40")
      }
    >
      <span className="grid size-10 shrink-0 place-items-center rounded-xl bg-card text-primary">
        {icon}
      </span>
      <span>
        <span className="block text-sm font-semibold text-ink">{title}</span>
        <span className="mt-1 block text-xs text-muted-foreground">{description}</span>
      </span>
    </button>
  );
}

export function QuizSourceForm({
  sourceMode,
  onSourceModeChange,
  subjects,
  subjectId,
  setSubjectId,
  subjectLoading,
  documents,
  documentsLoading,
  documentId,
  selectedDocument,
  onSelectDocument,
  selectedFile,
  fileInputRef,
  draggingFile,
  setDraggingFile,
  onFileSelected,
  onFileDrop,
  generating,
  detectingSubject,
  detectedSubject,
  creatingSuggestedSubject,
  onCreateSuggestedSubject,
  sourceText,
  setSourceText,
  textLength,
  focusTopic,
  setFocusTopic,
  detectedHeadings,
  title,
  setTitle,
  numberOfQuestions,
  setNumberOfQuestions,
  difficulty,
  setDifficulty,
  onGenerate,
}: {
  sourceMode: QuizSourceMode;
  onSourceModeChange: Dispatch<SetStateAction<QuizSourceMode>>;
  subjects: Subject[];
  subjectId: string;
  setSubjectId: Dispatch<SetStateAction<string>>;
  subjectLoading: boolean;
  documents: StudyDocument[];
  documentsLoading: boolean;
  documentId: string;
  selectedDocument: StudyDocument | null;
  onSelectDocument: (id: string) => void;
  selectedFile: File | null;
  fileInputRef: RefObject<HTMLInputElement | null>;
  draggingFile: boolean;
  setDraggingFile: Dispatch<SetStateAction<boolean>>;
  onFileSelected: (event: ChangeEvent<HTMLInputElement>) => void | Promise<void>;
  onFileDrop: (event: DragEvent<HTMLButtonElement>) => void;
  generating: boolean;
  detectingSubject: boolean;
  detectedSubject: SubjectDetectionResult | null;
  creatingSuggestedSubject: boolean;
  onCreateSuggestedSubject: () => void;
  sourceText: string;
  setSourceText: Dispatch<SetStateAction<string>>;
  textLength: number;
  focusTopic: string;
  setFocusTopic: Dispatch<SetStateAction<string>>;
  detectedHeadings: string[];
  title: string;
  setTitle: Dispatch<SetStateAction<string>>;
  numberOfQuestions: 5 | 10 | 15;
  setNumberOfQuestions: Dispatch<SetStateAction<5 | 10 | 15>>;
  difficulty: QuizDifficulty;
  setDifficulty: Dispatch<SetStateAction<QuizDifficulty>>;
  onGenerate: () => void;
}) {
  return (
    <div className="grid gap-5 xl:grid-cols-[minmax(0,1.4fr)_minmax(280px,.8fr)]">
      <div className="space-y-5">
        <SectionCard>
          <StepHeading
            step="1"
            title="Chọn nguồn tài liệu"
            detail="Tải file mới (tự nhận diện môn & lưu vào Tài liệu) hoặc chọn từ môn học đã có."
          />
          <div className="grid gap-3 sm:grid-cols-3">
            <SourceCard
              active={sourceMode === "upload"}
              icon={<Upload />}
              title="Tải file tạo nhanh"
              description="Chọn PDF hoặc TXT; không cần chọn môn trước."
              onClick={() => onSourceModeChange("upload")}
            />
            <SourceCard
              active={sourceMode === "document"}
              icon={<BookOpen />}
              title="Tài liệu đã có"
              description="Chọn tài liệu đã tải trong môn học."
              onClick={() => {
                onSourceModeChange("document");
                if (!subjectId && subjects[0]) setSubjectId(subjects[0].id);
              }}
            />
            <SourceCard
              active={sourceMode === "text"}
              icon={<FileText />}
              title="Dán văn bản"
              description="Dán nội dung học tập trực tiếp."
              onClick={() => {
                onSourceModeChange("text");
                if (!subjectId && subjects[0]) setSubjectId(subjects[0].id);
              }}
            />
          </div>

          {sourceMode === "upload" ? (
            <div className="mt-5 space-y-4">
              <input
                ref={fileInputRef}
                type="file"
                accept=".pdf,.txt,application/pdf,text/plain"
                aria-label="Chọn tệp PDF hoặc TXT"
                className="sr-only"
                onChange={(event) => {
                  void onFileSelected(event);
                }}
              />
              <button
                type="button"
                onClick={() => fileInputRef.current?.click()}
                onDragOver={(event) => {
                  event.preventDefault();
                  if (!generating) setDraggingFile(true);
                }}
                onDragLeave={() => setDraggingFile(false)}
                onDrop={onFileDrop}
                disabled={generating}
                className={`flex w-full flex-col items-center justify-center gap-2 rounded-2xl border-2 border-dashed px-4 py-8 text-center transition ${
                  draggingFile
                    ? "border-primary bg-accent/50"
                    : "border-border bg-muted/30 hover:border-primary/50 hover:bg-accent/30"
                }`}
              >
                <Upload className="size-7 text-primary" />
                {selectedFile ? (
                  <>
                    <span className="text-sm font-semibold text-ink">{selectedFile.name}</span>
                    <span className="text-xs text-muted-foreground">
                      {formatFileSize(selectedFile.size)} · Nhấn hoặc kéo thả tệp khác để đổi
                    </span>
                  </>
                ) : (
                  <>
                    <span className="text-sm font-semibold text-ink">
                      {draggingFile
                        ? "Thả tệp vào đây…"
                        : "Kéo thả file PDF hoặc TXT vào đây hoặc nhấn để chọn"}
                    </span>
                    <span className="text-xs text-muted-foreground">
                      AI sẽ tự nhận diện môn học, lưu file vào Tài liệu và sinh bộ đề (tối đa 10 MB).
                    </span>
                  </>
                )}
              </button>
              {detectingSubject && (
                <p className="flex items-center gap-2 text-xs text-muted-foreground">
                  <LoaderCircle className="size-3.5 animate-spin text-primary" />
                  AI đang đọc tài liệu để nhận diện môn học & lĩnh vực…
                </p>
              )}
              {detectedSubject && !detectingSubject && (
                <div className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-primary/20 bg-accent/40 p-3 text-xs">
                  <div className="min-w-0">
                    <p className="font-semibold text-ink">
                      <Sparkles className="mr-1 inline size-3.5 text-primary" />
                      Nhận diện: {detectedSubject.suggested_subject_name} · Lĩnh vực: {detectedSubject.field}
                    </p>
                    <p className="mt-0.5 text-muted-foreground">{detectedSubject.reason}</p>
                  </div>
                  {!detectedSubject.matched_subject_id && (
                    <Button
                      type="button"
                      size="sm"
                      variant="outline"
                      disabled={creatingSuggestedSubject}
                      onClick={onCreateSuggestedSubject}
                    >
                      {creatingSuggestedSubject ? "Đang tạo…" : "Tạo & chọn môn này"}
                    </Button>
                  )}
                </div>
              )}
              <label className="block space-y-2 text-sm font-medium text-ink">
                Môn học lưu tài liệu <span className="text-xs font-normal text-muted-foreground">(tùy chọn — để trống AI tự tạo)</span>
                <select
                  className={selectClass}
                  value={subjectId}
                  onChange={(event) => setSubjectId(event.target.value)}
                  disabled={subjectLoading}
                >
                  <option value="">
                    {detectedSubject && !detectedSubject.matched_subject_id
                      ? `Tự động tạo môn: ${detectedSubject.suggested_subject_name}`
                      : "Tự động nhận diện & lưu môn bằng AI"}
                  </option>
                  {subjects.map((subject) => (
                    <option key={subject.id} value={subject.id}>
                      {subject.name}
                    </option>
                  ))}
                </select>
              </label>
            </div>
          ) : (
            <div className="mt-5 space-y-4">
              <label className="block space-y-2 text-sm font-medium text-ink">
                Môn học
                <select
                  className={selectClass}
                  value={subjectId}
                  onChange={(event) => setSubjectId(event.target.value)}
                  disabled={subjectLoading || subjects.length === 0}
                >
                  <option value="">
                    {subjectLoading ? "Đang tải môn học…" : "Chọn môn học"}
                  </option>
                  {subjects.map((subject) => (
                    <option key={subject.id} value={subject.id}>
                      {subject.name}
                    </option>
                  ))}
                </select>
              </label>

              {sourceMode === "text" ? (
                <div>
                  <label htmlFor="source-text" className="mb-2 block text-sm font-medium text-ink">
                    Văn bản nguồn
                  </label>
                  <Textarea
                    id="source-text"
                    rows={9}
                    value={sourceText}
                    onChange={(event) => setSourceText(event.target.value)}
                    placeholder="Dán nội dung tài liệu tại đây…"
                  />
                  <div
                    className={
                      "mt-2 flex justify-between text-xs " +
                      (textLength > MAX_SOURCE_CHARS ? "text-destructive" : "text-muted-foreground")
                    }
                  >
                    <span>Yêu cầu từ 150 đến 15.000 ký tự.</span>
                    <span>{textLength.toLocaleString("vi-VN")} / 15.000</span>
                  </div>
                </div>
              ) : (
                <div>
                  <label htmlFor="source-document" className="mb-2 block text-sm font-medium text-ink">
                    Tài liệu nguồn
                  </label>
                  <select
                    id="source-document"
                    className={selectClass}
                    value={documentId}
                    onChange={(event) => onSelectDocument(event.target.value)}
                    disabled={!subjectId || documentsLoading}
                  >
                    <option value="">
                      {documentsLoading ? "Đang tải tài liệu…" : "Chọn tài liệu đã tải"}
                    </option>
                    {documents.map((document) => (
                      <option key={document.id} value={document.id}>
                        {document.title} ({document.file_type})
                      </option>
                    ))}
                  </select>
                  {!documentsLoading && documents.length === 0 && (
                    <p className="mt-2 text-sm text-muted-foreground">
                      Môn học này chưa có tài liệu. Bạn có thể chuyển sang tab “Tải file tạo nhanh” hoặc tải ở{" "}
                      <Link className="font-medium text-primary underline" to="/documents">
                        trang Tài liệu
                      </Link>
                      .
                    </p>
                  )}
                  {selectedDocument && (
                    <p className="mt-2 text-xs text-muted-foreground">
                      Nội dung trích xuất: {selectedDocument.file_name}
                    </p>
                  )}
                </div>
              )}
            </div>
          )}
        </SectionCard>
        <SectionCard>
          <StepHeading
            step="2"
            title="Cấu hình bộ đề"
            detail="Tiêu đề tự gợi ý theo tên file; bạn có thể chỉnh số câu và độ khó."
          />
          <label className="mb-4 block space-y-2 text-sm font-medium text-ink">
            Tiêu đề bộ đề
            <Input
              value={title}
              maxLength={200}
              onChange={(event) => setTitle(event.target.value)}
              placeholder="Tự điền theo tên file hoặc nhập tiêu đề…"
            />
          </label>
          {sourceMode !== "text" && (
            <div className="mb-4 space-y-2">
              <label className="block space-y-2 text-sm font-medium text-ink">
                Chương / chủ đề muốn đưa vào đề{" "}
                <span className="text-xs font-normal text-muted-foreground">
                  (tùy chọn — chọn nhiều chương hoặc để trống để tổng hợp toàn bài)
                </span>
                <Input
                  value={focusTopic}
                  maxLength={240}
                  onChange={(event) => setFocusTopic(event.target.value)}
                  placeholder="Ví dụ: Chương 1, Chương 2, Chương 3 hoặc để trống để tổng hợp"
                />
              </label>
              {detectedHeadings.length > 0 && (
                <div className="flex flex-wrap gap-1.5">
                  <button
                    type="button"
                    onClick={() => setFocusTopic("")}
                    className={`rounded-full border px-2.5 py-1 text-xs transition ${
                      !focusTopic.trim()
                        ? "border-primary bg-accent text-primary"
                        : "border-border bg-muted/40 text-muted-foreground hover:text-ink"
                    }`}
                  >
                    Tổng hợp tất cả
                  </button>
                  {detectedHeadings.map((heading) => {
                    const selectedList = focusTopic
                      .split(/[,;\n]+/)
                      .map((item) => item.trim())
                      .filter(Boolean);
                    const isSelected = selectedList.includes(heading);
                    return (
                      <button
                        key={heading}
                        type="button"
                        onClick={() => {
                          const next = isSelected
                            ? selectedList.filter((item) => item !== heading)
                            : [...selectedList, heading];
                          setFocusTopic(next.join(", "));
                        }}
                        className={`rounded-full border px-2.5 py-1 text-xs transition ${
                          isSelected
                            ? "border-primary bg-accent text-primary"
                            : "border-border bg-muted/40 text-muted-foreground hover:text-ink"
                        }`}
                      >
                        {heading}
                      </button>
                    );
                  })}
                </div>
              )}
            </div>
          )}
          <div className="grid gap-4 sm:grid-cols-2">
            <label className="space-y-2 text-sm font-medium text-ink">
              Số câu hỏi
              <select
                className={selectClass}
                value={numberOfQuestions}
                onChange={(event) =>
                  setNumberOfQuestions(parseQuestionCount(event.target.value))
                }
              >
                {[5, 10, 15].map((count) => (
                  <option key={count} value={count}>
                    {count} câu
                  </option>
                ))}
              </select>
            </label>
            <label className="space-y-2 text-sm font-medium text-ink">
              Độ khó
              <select
                className={selectClass}
                value={difficulty}
                onChange={(event) => {
                  const selected = event.target.value;
                  if (isDifficulty(selected)) setDifficulty(selected);
                }}
              >
                {DIFFICULTIES.map((item) => (
                  <option key={item.value} value={item.value}>
                    {item.label}
                  </option>
                ))}
              </select>
            </label>
          </div>
        </SectionCard>
        <div className="flex justify-end">
          <Button
            onClick={onGenerate}
            disabled={
              generating ||
              detectingSubject ||
              subjectLoading ||
              (sourceMode !== "upload" && subjects.length === 0) ||
              (sourceMode === "document" && documentsLoading)
            }
          >
            {generating ? <LoaderCircle className="animate-spin" /> : <Sparkles />}
            {generating ? "Đang tạo bản xem trước…" : "Tạo bản xem trước"}
          </Button>
        </div>
      </div>
      <aside>
        <SectionCard className="bg-accent/40">
          <span className="grid size-11 place-items-center rounded-2xl bg-card text-primary shadow-sm">
            <Sparkles className="size-5" />
          </span>
          <h2 className="mt-4 font-semibold text-ink">Bạn sẽ xem lại trước khi lưu</h2>
          <p className="mt-2 text-sm leading-6 text-muted-foreground">
            AI chưa lưu bộ đề chính thức. Bạn có thể sửa câu hỏi, lựa chọn, đáp án, giải thích
            và xóa câu trước khi xác nhận.
          </p>
          <div className="mt-5 space-y-3 border-t border-primary/10 pt-4 text-sm text-ink">
            <p className="flex items-center gap-2">
              <Check className="size-4 text-success" /> Tự nhận diện & tạo môn học từ file
            </p>
            <p className="flex items-center gap-2">
              <Check className="size-4 text-success" /> Tự lưu file vào thư viện Tài liệu
            </p>
            <p className="flex items-center gap-2">
              <Check className="size-4 text-success" /> Mỗi câu có 4 lựa chọn A/B/C/D
            </p>
          </div>
        </SectionCard>
      </aside>
    </div>
  );
}

export function ErrorAlert({ message }: { message: string }) {
  return (
    <Alert variant="destructive" role="alert">
      <AlertCircle className="size-4" />
      <AlertTitle>Không thể hoàn thành yêu cầu</AlertTitle>
      <AlertDescription>{message}</AlertDescription>
    </Alert>
  );
}

export function formatGenerationError(cause: unknown): string {
  const error = extractApiError(cause);
  if (error.code === "INVALID_SOURCE_LENGTH") {
    return "Văn bản nguồn phải có từ 150 đến 15.000 ký tự. Hãy kiểm tra nội dung rồi thử lại.";
  }
  if (error.status === 429) {
    const retryAt = readRetryAt(cause);
    const retryMessage = retryAt
      ? " Bạn có thể thử lại lúc " +
        new Date(retryAt).toLocaleTimeString("vi-VN") +
        "."
      : " Vui lòng chờ ít nhất 30 giây trước lần tạo tiếp theo.";
    return "Bạn đã đạt giới hạn tạo đề." + retryMessage;
  }
  if (error.status === 504) {
    return "Gemini phản hồi quá thời gian chờ. Hãy thử lại sau.";
  }
  if (error.code === "AI_INVALID_RESPONSE") {
    return "AI chưa tạo đủ cấu trúc câu hỏi hợp lệ. Hãy thử lại với nội dung nguồn rõ hơn.";
  }
  return error.message;
}

export function difficultyLabel(difficulty: QuizDifficulty): string {
  return DIFFICULTIES.find((item) => item.value === difficulty)?.label ?? difficulty;
}

function readRetryAt(cause: unknown): string | undefined {
  if (
    !isRecord(cause) ||
    !isRecord(cause["response"]) ||
    !isRecord(cause["response"]["data"])
  ) {
    return undefined;
  }
  const retryAt = cause["response"]["data"]["retry_at"];
  return typeof retryAt === "string" ? retryAt : undefined;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null;
}
