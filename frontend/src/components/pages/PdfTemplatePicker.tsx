import { ArrowLeft, Check } from "lucide-react";
import { Button } from "@/components/ui/button";
import {
  PDF_TEMPLATES,
  type PdfTemplateDefinition,
  type PdfTemplateId,
} from "@/lib/pdf-templates";
import type { PdfExportMode } from "@/types/quiz";

interface PdfTemplatePickerProps {
  mode: PdfExportMode;
  selectedTemplateId: PdfTemplateId;
  canReturnToEditor: boolean;
  onModeChange: (mode: PdfExportMode) => void;
  onSelectTemplate: (templateId: PdfTemplateId) => void;
  onReturnToEditor: () => void;
}

export function PdfTemplatePicker({
  mode,
  selectedTemplateId,
  canReturnToEditor,
  onModeChange,
  onSelectTemplate,
  onReturnToEditor,
}: PdfTemplatePickerProps) {
  return (
    <div className="flex min-h-0 flex-1 flex-col overflow-hidden bg-muted/30">
      <div className="flex shrink-0 flex-wrap items-center justify-between gap-3 border-b bg-background px-5 py-3.5">
        <div>
          <h3 className="text-base font-semibold text-ink">Chọn mẫu trình bày đề PDF</h3>
          <p className="mt-0.5 text-xs text-muted-foreground">
            Chọn một mẫu phù hợp — bạn vẫn có thể chỉnh sửa trực tiếp mọi chữ và định dạng kiểu Word ở bước tiếp theo.
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <div className="inline-flex rounded-lg bg-muted p-0.5">
            <Button
              type="button"
              size="sm"
              variant={mode === "blank" ? "secondary" : "ghost"}
              className={`h-7 px-3 text-xs ${mode === "blank" ? "bg-background shadow-sm" : ""}`}
              onClick={() => onModeChange("blank")}
            >
              {mode === "blank" && <Check className="size-3.5" />}
              Đề trắng
            </Button>
            <Button
              type="button"
              size="sm"
              variant={mode === "answer" ? "secondary" : "ghost"}
              className={`h-7 px-3 text-xs ${mode === "answer" ? "bg-background shadow-sm" : ""}`}
              onClick={() => onModeChange("answer")}
            >
              {mode === "answer" && <Check className="size-3.5" />}
              Đề kèm đáp án
            </Button>
          </div>
          {canReturnToEditor && (
            <Button type="button" size="sm" variant="outline" onClick={onReturnToEditor}>
              <ArrowLeft className="size-3.5" />
              Quay lại trang sửa
            </Button>
          )}
        </div>
      </div>

      <div className="min-h-0 flex-1 overflow-y-auto p-5">
        <div className="mx-auto grid max-w-[1120px] gap-4 sm:grid-cols-2 lg:grid-cols-3">
          {PDF_TEMPLATES.map((template) => {
            const active = canReturnToEditor && selectedTemplateId === template.id;
            return (
              <button
                key={template.id}
                type="button"
                onClick={() => onSelectTemplate(template.id)}
                className={`group flex flex-col overflow-hidden rounded-xl border bg-card text-left shadow-sm transition-all hover:border-primary/60 hover:shadow-md focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring ${
                  active ? "border-primary ring-1 ring-primary/30" : "border-border"
                }`}
              >
                <TemplateThumbnail template={template} mode={mode} />
                <div className="flex flex-1 flex-col gap-2 border-t p-3.5">
                  <div className="flex items-start justify-between gap-2">
                    <span className="font-semibold text-ink group-hover:text-primary">
                      {template.name}
                    </span>
                    {active && (
                      <span className="inline-flex shrink-0 items-center gap-1 rounded-full bg-primary/10 px-2 py-0.5 text-[11px] font-medium text-primary">
                        <Check className="size-3" />
                        Đang dùng
                      </span>
                    )}
                  </div>
                  <p className="text-xs leading-5 text-muted-foreground">{template.description}</p>
                  <div className="mt-auto flex flex-wrap gap-1.5 pt-1">
                    {template.tags.map((tag) => (
                      <span
                        key={tag}
                        className="rounded-md bg-muted px-2 py-0.5 text-[11px] font-medium text-muted-foreground"
                      >
                        {tag}
                      </span>
                    ))}
                  </div>
                </div>
              </button>
            );
          })}
        </div>
      </div>
    </div>
  );
}

function OfficialMiniHeader({
  boxed,
  showNote,
  rightDivider,
}: {
  boxed: boolean;
  showNote: boolean;
  rightDivider: boolean;
}) {
  return (
    <div className="grid grid-cols-[42%_1fr] items-start gap-2">
      <div className="flex flex-col items-center gap-0.5">
        <div className="h-1 w-14 rounded-full bg-slate-700" />
        <div className="h-1 w-12 rounded-full bg-slate-500" />
        {boxed ? (
          <div className="mt-0.5 border border-slate-800 px-2 py-0.5">
            <div className="h-1 w-11 rounded-full bg-slate-800" />
          </div>
        ) : (
          <>
            <div className="my-0.5 w-10 border-t border-slate-800" />
            <div className="h-1 w-12 rounded-full bg-slate-800" />
          </>
        )}
        {showNote && <div className="mt-0.5 h-1 w-10 rounded-full bg-slate-300" />}
      </div>
      <div className="flex flex-col items-center gap-1">
        <div className="h-1.5 w-full rounded-full bg-slate-800" />
        <div className="h-1 w-3/4 rounded-full bg-slate-700" />
        <div className="h-1 w-2/3 rounded-full bg-slate-400" />
        {rightDivider && <div className="mt-0.5 w-10 border-t border-slate-800" />}
      </div>
    </div>
  );
}

function MiniQuestions({ accentColor, mode }: { accentColor: string; mode: PdfExportMode }) {
  return (
    <div className="mt-auto space-y-1.5 pt-2">
      {[0, 1].map((idx) => (
        <div key={idx} className="space-y-1">
          <div className="flex items-center gap-1">
            <div className="h-1.5 w-5 rounded-full" style={{ backgroundColor: accentColor }} />
            <div className="h-1.5 flex-1 rounded-full bg-slate-700/80" />
          </div>
          <div className="grid grid-cols-2 gap-1 pl-2">
            <div className="h-1 rounded-full bg-slate-300" />
            <div className="h-1 rounded-full bg-slate-300" />
            <div className="h-1 rounded-full bg-slate-300" />
            <div
              className="h-1 rounded-full"
              style={{
                backgroundColor: mode === "answer" && idx === 0 ? "#10b981" : "#cbd5e1",
              }}
            />
          </div>
        </div>
      ))}
    </div>
  );
}

function TemplateThumbnail({
  template,
  mode,
}: {
  template: PdfTemplateDefinition;
  mode: PdfExportMode;
}) {
  const { layoutKind, accentColor, headerBg } = template.preview;

  return (
    <div className="bg-slate-100/80 p-3.5">
      <div className="mx-auto flex h-[154px] w-full max-w-[238px] flex-col rounded-[3px] border border-slate-200 bg-white p-2.5 shadow-xs">
        {layoutKind === "official-boxed" && (
          <OfficialMiniHeader boxed showNote rightDivider={false} />
        )}
        {layoutKind === "official-underline" && (
          <OfficialMiniHeader boxed={false} showNote={false} rightDivider />
        )}
        {layoutKind === "official-made" && (
          <>
            <OfficialMiniHeader boxed={false} showNote rightDivider />
            {mode === "blank" && (
              <div className="mt-2 flex items-center justify-between gap-2">
                <div className="flex-1 space-y-1">
                  <div className="h-1 w-4/5 rounded-full bg-slate-400" />
                  <div className="h-1 w-3/5 rounded-full bg-slate-400" />
                </div>
                <div className="border border-slate-800 px-2 py-1">
                  <div className="h-1 w-8 rounded-full bg-slate-800" />
                </div>
              </div>
            )}
          </>
        )}
        {layoutKind === "official-hocky" && (
          <>
            <OfficialMiniHeader boxed showNote rightDivider />
            {mode === "blank" && (
              <div className="mt-2 flex items-center gap-2">
                <div className="h-1 w-24 rounded-full bg-slate-400" />
                <div className="h-1 w-14 rounded-full bg-slate-400" />
              </div>
            )}
          </>
        )}
        {layoutKind === "school-score-table" && (
          <div className="space-y-1">
            <div className="h-1.5 w-24 rounded-full bg-slate-800" />
            <div className="h-1 w-32 rounded-full bg-slate-300" />
            <div className="mx-auto h-2 w-4/5 rounded-full bg-slate-800" />
            {mode === "blank" && (
              <div className="mt-1 grid grid-cols-[44%_15%_41%] border border-slate-800">
                <div className="border-b border-r border-slate-800 bg-slate-100 py-0.5">
                  <div className="mx-auto h-1 w-10 rounded-full bg-slate-700" />
                </div>
                <div className="border-b border-r border-slate-800 bg-slate-100 py-0.5">
                  <div className="mx-auto h-1 w-4 rounded-full bg-slate-700" />
                </div>
                <div className="border-b border-slate-800 bg-slate-100 py-0.5">
                  <div className="mx-auto h-1 w-12 rounded-full bg-slate-700" />
                </div>
                <div className="space-y-1 border-r border-slate-800 p-1">
                  <div className="h-1 w-12 rounded-full bg-slate-300" />
                  <div className="h-1 w-8 rounded-full bg-slate-300" />
                </div>
                <div className="h-5 border-r border-slate-800" />
                <div className="h-5" />
              </div>
            )}
          </div>
        )}
        {layoutKind === "modern-card" && (
          <>
            <div
              className="overflow-hidden rounded-[2px] border border-slate-200 pb-1.5"
              style={{ backgroundColor: headerBg }}
            >
              <div className="h-[2.5px] w-full" style={{ backgroundColor: accentColor }} />
              <div className="space-y-1 px-2 pt-1">
                <div
                  className="h-1 w-14 rounded-full opacity-80"
                  style={{ backgroundColor: accentColor }}
                />
                <div className="h-2 w-4/5 rounded-full bg-slate-800" />
                <div className="h-1 w-3/5 rounded-full bg-slate-300" />
              </div>
            </div>
            {mode === "blank" && (
              <div className="mt-1.5 flex items-center gap-2 rounded-[2px] border border-slate-200 px-1.5 py-1">
                <div className="h-1 w-16 rounded-full bg-slate-300" />
                <div className="h-1 w-8 rounded-full bg-slate-200" />
              </div>
            )}
          </>
        )}

        <MiniQuestions accentColor={accentColor} mode={mode} />
      </div>
    </div>
  );
}
