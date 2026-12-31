import type { RefObject } from "react";
import { BookOpen, FileText, Upload } from "lucide-react";
import { Input } from "@/components/ui/input";
import { Textarea } from "@/components/ui/textarea";
import {
  DIFFICULTIES,
  isDifficulty,
  MAX_SOURCE_CHARS,
  QuestionCountField,
  selectClass,
} from "@/components/pages/QuizGenerationComponents";
import {
  ACCEPTED_DOCUMENT_EXTENSIONS,
  extractPastedFiles,
  formatFileSize,
  MAX_UPLOAD_BATCH_FILES,
  validateDocumentBatch,
} from "@/lib/document-helpers";
import type { StudyDocument } from "@/types/document";
import type { QuizDifficulty } from "@/types/quiz-generation";

export type AppendSourceMode = "document" | "upload" | "text";

export function AppendQuestionsFormFields({
  subjectName,
  sourceMode,
  onSourceModeChange,
  documents,
  documentsLoading,
  documentId,
  onSelectDocument,
  fileInputRef,
  selectedFiles,
  onSelectedFilesChange,
  onFileChange,
  sourceText,
  onSourceTextChange,
  textLength,
  focusTopic,
  onFocusTopicChange,
  detectedHeadings,
  numberOfQuestions,
  onNumberOfQuestionsChange,
  maxAddable,
  difficulty,
  onDifficultyChange,
  generating,
  onError,
}: {
  subjectName: string;
  sourceMode: AppendSourceMode;
  onSourceModeChange: (mode: AppendSourceMode) => void;
  documents: StudyDocument[];
  documentsLoading: boolean;
  documentId: string;
  onSelectDocument: (id: string) => void;
  fileInputRef: RefObject<HTMLInputElement | null>;
  selectedFiles: File[];
  onSelectedFilesChange: (files: File[]) => void;
  onFileChange: (event: React.ChangeEvent<HTMLInputElement>) => void;
  sourceText: string;
  onSourceTextChange: (value: string) => void;
  textLength: number;
  focusTopic: string;
  onFocusTopicChange: (value: string) => void;
  detectedHeadings: string[];
  numberOfQuestions: number;
  onNumberOfQuestionsChange: (value: number) => void;
  maxAddable: number;
  difficulty: QuizDifficulty;
  onDifficultyChange: (value: QuizDifficulty) => void;
  generating: boolean;
  onError: (msg: string) => void;
}) {
  return (
    <div className="space-y-4">
      <div className="grid gap-2 sm:grid-cols-3">
        {(
          [
            { id: "document", label: "Tài liệu đã có", icon: BookOpen },
            { id: "upload", label: "Tải file mới", icon: Upload },
            { id: "text", label: "Dán văn bản", icon: FileText },
          ] as const
        ).map(({ id, label, icon: Icon }) => (
          <button
            key={id}
            type="button"
            aria-pressed={sourceMode === id}
            onClick={() => {
              onError("");
              onSourceModeChange(id);
            }}
            className={`flex items-center justify-center gap-2 rounded-xl border-2 px-3 py-2.5 text-sm font-medium transition ${
              sourceMode === id
                ? "border-primary bg-accent/40 text-primary"
                : "border-border text-ink hover:border-primary/40"
            }`}
          >
            <Icon className="size-4" />
            {label}
          </button>
        ))}
      </div>

      {sourceMode === "document" && (
        <div className="space-y-2">
          <label htmlFor="append-source-document" className="block text-sm font-medium text-ink">
            Tài liệu nguồn trong môn {subjectName}
          </label>
          <select
            id="append-source-document"
            className={selectClass}
            value={documentId}
            onChange={(event) => onSelectDocument(event.target.value)}
            disabled={documentsLoading || documents.length === 0}
          >
            <option value="">
              {documentsLoading
                ? "Đang tải tài liệu…"
                : documents.length === 0
                  ? "Môn học chưa có tài liệu"
                  : "Chọn tài liệu"}
            </option>
            {documents.map((doc) => (
              <option key={doc.id} value={doc.id}>
                {doc.title} ({doc.file_type})
              </option>
            ))}
          </select>
        </div>
      )}

      {sourceMode === "upload" && (
        <div
          className="space-y-2"
          onPaste={(event) => {
            if (generating) return;
            const pasted = extractPastedFiles(event.clipboardData);
            if (pasted.length > 0) {
              event.preventDefault();
              const combined = [...selectedFiles, ...pasted];
              const err = validateDocumentBatch(combined);
              if (err) {
                onError(err);
                return;
              }
              onError("");
              onSelectedFilesChange(combined);
            }
          }}
        >
          <input
            ref={fileInputRef}
            type="file"
            multiple
            accept={ACCEPTED_DOCUMENT_EXTENSIONS}
            aria-label="Chọn tệp PDF, TXT hoặc ảnh bổ sung"
            className="sr-only"
            onChange={onFileChange}
          />
          <button
            type="button"
            onClick={() => fileInputRef.current?.click()}
            disabled={generating}
            className="flex w-full flex-col items-center justify-center gap-1.5 rounded-2xl border-2 border-dashed border-border bg-muted/30 px-4 py-6 text-center transition hover:border-primary/50 hover:bg-accent/30"
          >
            <Upload className="size-6 text-primary" />
            {selectedFiles.length > 0 ? (
              <>
                <span className="text-sm font-semibold text-ink">
                  Đã chọn {selectedFiles.length} tệp ({selectedFiles[0]!.name}
                  {selectedFiles.length > 1 ? ` +${selectedFiles.length - 1}` : ""})
                </span>
                <span className="text-xs text-muted-foreground">
                  Tổng {formatFileSize(selectedFiles.reduce((sum, f) => sum + f.size, 0))} · Nhấn
                  để đổi tệp
                </span>
              </>
            ) : (
              <>
                <span className="text-sm font-medium text-ink">
                  Chọn PDF, TXT hoặc ảnh (tối đa {MAX_UPLOAD_BATCH_FILES} tệp, ≤ 50 MB/tệp)
                </span>
                <span className="text-xs text-muted-foreground">
                  Hỗ trợ dán ảnh (Ctrl+V). Tệp được lưu vào môn {subjectName}.
                </span>
              </>
            )}
          </button>
        </div>
      )}

      {sourceMode === "text" && (
        <div className="space-y-2">
          <label htmlFor="append-source-text" className="block text-sm font-medium text-ink">
            Văn bản nguồn
          </label>
          <Textarea
            id="append-source-text"
            rows={6}
            value={sourceText}
            onChange={(event) => onSourceTextChange(event.target.value)}
            placeholder="Dán nội dung chương/bài muốn bổ sung câu hỏi…"
          />
          <div
            className={`flex justify-between text-xs ${
              textLength > MAX_SOURCE_CHARS ? "text-destructive" : "text-muted-foreground"
            }`}
          >
            <span>Yêu cầu từ 150 đến 60.000 ký tự.</span>
            <span>{textLength.toLocaleString("vi-VN")} / 60.000</span>
          </div>
        </div>
      )}

      {sourceMode !== "text" && (
        <div className="space-y-2">
          <label htmlFor="append-focus-topic" className="block text-sm font-medium text-ink">
            Chương / chủ đề ưu tiên{" "}
            <span className="text-xs font-normal text-muted-foreground">
              (tùy chọn — để trống để tổng hợp)
            </span>
          </label>
          <Input
            id="append-focus-topic"
            value={focusTopic}
            maxLength={240}
            onChange={(event) => onFocusTopicChange(event.target.value)}
            placeholder="Ví dụ: Chương 4, Chương 5"
          />
          {detectedHeadings.length > 0 && (
            <div className="flex flex-wrap gap-1.5">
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
                      onFocusTopicChange(next.join(", "));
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
          max={Math.max(1, maxAddable)}
          onChange={onNumberOfQuestionsChange}
          disabled={generating || maxAddable <= 0}
        />
        <label className="space-y-2 text-sm font-medium text-ink">
          Độ khó
          <select
            className={selectClass}
            value={difficulty}
            onChange={(event) => {
              if (isDifficulty(event.target.value)) onDifficultyChange(event.target.value);
            }}
            disabled={generating}
          >
            {DIFFICULTIES.map((item) => (
              <option key={item.value} value={item.value}>
                {item.label}
              </option>
            ))}
          </select>
        </label>
      </div>
    </div>
  );
}
