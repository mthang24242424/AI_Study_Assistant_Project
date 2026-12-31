import type { ChangeEvent, ClipboardEvent, Dispatch, DragEvent, RefObject, ReactNode, SetStateAction } from "react";
import { AlertCircle, BookOpen, Check, FileText, Image as ImageIcon, LoaderCircle, Sparkles, Upload } from "lucide-react";
import { Link } from "@tanstack/react-router";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Textarea } from "@/components/ui/textarea";
import { SectionCard } from "@/components/layout/PageLayout";
import { QuizSourceUploadPanel } from "@/components/pages/QuizSourceUploadPanel";
import {
  extractPastedFiles,
  formatFileSize,
  isImageFileType,
  MAX_UPLOAD_BATCH_FILES,
} from "@/lib/document-helpers";
import { extractApiError } from "@/lib/api-client";
import { QuizGenerationStreamError } from "@/lib/quiz-generation-api";
import {
  parseQuestionCount,
  QuestionCountField,
  SINGLE_BATCH_THRESHOLD,
} from "@/components/pages/QuestionCountField";
import type { SubjectDetectionResult } from "@/lib/subject-detect";
import type { DocumentStorageProvider, GoogleDriveStatus, StudyDocument } from "@/types/document";
import type { Subject } from "@/types/subject";
import type { QuizDifficulty } from "@/types/quiz-generation";

export { parseQuestionCount, QuestionCountField, SINGLE_BATCH_THRESHOLD };
export type QuizSourceMode = "upload" | "document" | "text";
export const MAX_SOURCE_CHARS = 60_000;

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
  selectedDocumentIds,
  onToggleDocument,
  selectedFiles,
  onRemoveFile,
  fileInputRef,
  draggingFile,
  setDraggingFile,
  onFilesSelected,
  onFilesDrop,
  onFilesPasted,
  storageProvider,
  onChangeStorageProvider,
  driveStatus,
  onConnectDrive,
  onOpenDrivePicker,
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
  selectedDocumentIds: string[];
  onToggleDocument: (id: string) => void;
  selectedFiles: File[];
  onRemoveFile: (index: number) => void;
  fileInputRef: RefObject<HTMLInputElement | null>;
  draggingFile: boolean;
  setDraggingFile: Dispatch<SetStateAction<boolean>>;
  onFilesSelected: (event: ChangeEvent<HTMLInputElement>) => void | Promise<void>;
  onFilesDrop: (event: DragEvent<HTMLButtonElement>) => void;
  onFilesPasted: (files: File[]) => void;
  storageProvider: DocumentStorageProvider;
  onChangeStorageProvider: (provider: DocumentStorageProvider) => void;
  driveStatus: GoogleDriveStatus | null;
  onConnectDrive: () => void;
  onOpenDrivePicker: () => void;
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
  numberOfQuestions: number;
  setNumberOfQuestions: Dispatch<SetStateAction<number>>;
  difficulty: QuizDifficulty;
  setDifficulty: Dispatch<SetStateAction<QuizDifficulty>>;
  onGenerate: () => void;
}) {
  function handlePaste(event: ClipboardEvent<HTMLDivElement>) {
    if (generating || sourceMode !== "upload") return;
    const pasted = extractPastedFiles(event.clipboardData);
    if (pasted.length > 0) {
      event.preventDefault();
      onFilesPasted(pasted);
    }
  }

  return (
    <div className="grid gap-5 xl:grid-cols-[minmax(0,1.4fr)_minmax(280px,.8fr)]" onPaste={handlePaste}>
      <div className="space-y-5">
        <SectionCard>
          <StepHeading
            step="1"
            title="Chọn nguồn tài liệu"
            detail="Tải nhiều tệp/ảnh (tự nhận diện môn), chọn nhiều tài liệu đã có hoặc dán văn bản."
          />
          <div className="grid gap-3 sm:grid-cols-3">
            <SourceCard
              active={sourceMode === "upload"}
              icon={<Upload />}
              title="Tải file tạo nhanh"
              description="PDF, TXT, ảnh (≤ 20 tệp); hỗ trợ Ctrl+V."
              onClick={() => onSourceModeChange("upload")}
            />
            <SourceCard
              active={sourceMode === "document"}
              icon={<BookOpen />}
              title="Tài liệu đã có"
              description="Tick chọn 1 hoặc nhiều tài liệu."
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
            <QuizSourceUploadPanel
              subjects={subjects}
              subjectId={subjectId}
              setSubjectId={setSubjectId}
              subjectLoading={subjectLoading}
              selectClass={selectClass}
              selectedFiles={selectedFiles}
              onRemoveFile={onRemoveFile}
              fileInputRef={fileInputRef}
              draggingFile={draggingFile}
              setDraggingFile={setDraggingFile}
              onFilesSelected={onFilesSelected}
              onFilesDrop={onFilesDrop}
              storageProvider={storageProvider}
              onChangeStorageProvider={onChangeStorageProvider}
              driveStatus={driveStatus}
              onConnectDrive={onConnectDrive}
              onOpenDrivePicker={onOpenDrivePicker}
              generating={generating}
              detectingSubject={detectingSubject}
              detectedSubject={detectedSubject}
              creatingSuggestedSubject={creatingSuggestedSubject}
              onCreateSuggestedSubject={onCreateSuggestedSubject}
            />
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
                    <span>Yêu cầu từ 150 đến 60.000 ký tự.</span>
                    <span>{textLength.toLocaleString("vi-VN")} / 60.000</span>
                  </div>
                </div>
              ) : (
                <div className="space-y-2">
                  <div className="flex items-center justify-between gap-2">
                    <span className="text-sm font-medium text-ink">
                      Tài liệu nguồn (chọn tối đa {MAX_UPLOAD_BATCH_FILES})
                    </span>
                    <span className="text-xs text-muted-foreground">
                      Đã chọn {selectedDocumentIds.length}
                    </span>
                  </div>
                  {documentsLoading ? (
                    <p className="py-4 text-sm text-muted-foreground">Đang tải tài liệu…</p>
                  ) : documents.length === 0 ? (
                    <p className="text-sm text-muted-foreground">
                      Môn học này chưa có tài liệu. Bạn có thể chuyển sang tab “Tải file tạo nhanh” hoặc tải ở{" "}
                      <Link className="font-medium text-primary underline" to="/documents">
                        trang Tài liệu
                      </Link>
                      .
                    </p>
                  ) : (
                    <div className="max-h-60 space-y-1.5 overflow-y-auto pr-1">
                      {documents.map((doc) => {
                        const checked = selectedDocumentIds.includes(doc.id);
                        const isImg = isImageFileType(doc.file_type);
                        return (
                          <button
                            key={doc.id}
                            type="button"
                            aria-pressed={checked}
                            onClick={() => onToggleDocument(doc.id)}
                            className={`flex w-full items-center gap-3 rounded-xl border p-2.5 text-left text-xs transition ${
                              checked
                                ? "border-primary bg-accent/40"
                                : "border-border bg-card hover:border-primary/40"
                            }`}
                          >
                            <span
                              className={`grid size-4 shrink-0 place-items-center rounded border ${
                                checked
                                  ? "border-primary bg-primary text-primary-foreground"
                                  : "border-input bg-background"
                              }`}
                            >
                              {checked && <Check className="size-3" />}
                            </span>
                            <span className="grid size-8 shrink-0 place-items-center rounded-lg bg-muted text-primary">
                              {isImg ? <ImageIcon className="size-4" /> : <FileText className="size-4" />}
                            </span>
                            <div className="min-w-0 flex-1">
                              <p className="truncate font-medium text-ink">{doc.title}</p>
                              <p className="truncate text-muted-foreground">
                                {doc.file_type} · {formatFileSize(doc.file_size)}
                                {doc.storage_provider === "GOOGLE_DRIVE" ? " · Google Drive" : ""}
                              </p>
                            </div>
                          </button>
                        );
                      })}
                    </div>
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
          <div className="grid gap-4 sm:grid-cols-[minmax(0,1.4fr)_minmax(0,1fr)]">
            <QuestionCountField
              value={numberOfQuestions}
              onChange={(next) => setNumberOfQuestions(next)}
              disabled={generating}
            />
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
            {generating
              ? numberOfQuestions > SINGLE_BATCH_THRESHOLD
                ? "Đang sinh bộ đề (2 đợt)…"
                : "Đang tạo bản xem trước…"
              : "Tạo bản xem trước"}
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
              <Check className="size-4 text-success" /> Đọc trực tiếp PDF, TXT và ảnh chụp
            </p>
            <p className="flex items-center gap-2">
              <Check className="size-4 text-success" /> Tổng hợp từ tối đa {MAX_UPLOAD_BATCH_FILES} tệp/lần
            </p>
            <p className="flex items-center gap-2">
              <Check className="size-4 text-success" /> Hỗ trợ Google Drive & dán ảnh Ctrl+V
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
  if (cause instanceof QuizGenerationStreamError) {
    if (cause.code === "INVALID_SOURCE_LENGTH") {
      return "Văn bản nguồn phải có từ 150 đến 60.000 ký tự. Hãy kiểm tra nội dung rồi thử lại.";
    }
    if (cause.status === 429) {
      const retryMessage = cause.retryAt
        ? " Bạn có thể thử lại lúc " +
          new Date(cause.retryAt).toLocaleTimeString("vi-VN") +
          "."
        : " Vui lòng chờ ít nhất 30 giây trước lần tạo tiếp theo.";
      return "Bạn đã đạt giới hạn tạo đề." + retryMessage;
    }
    if (cause.status === 504) {
      return "Gemini phản hồi quá thời gian chờ. Hãy thử lại sau.";
    }
    if (cause.code === "AI_INVALID_RESPONSE") {
      return "AI chưa tạo đủ cấu trúc câu hỏi hợp lệ. Hãy thử lại với nội dung nguồn rõ hơn.";
    }
    return cause.message;
  }
  const error = extractApiError(cause);
  if (error.code === "INVALID_SOURCE_LENGTH") {
    return "Văn bản nguồn phải có từ 150 đến 60.000 ký tự. Hãy kiểm tra nội dung rồi thử lại.";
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
