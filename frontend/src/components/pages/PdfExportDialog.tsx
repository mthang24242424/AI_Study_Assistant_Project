import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { FileText, LayoutTemplate } from "lucide-react";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { PdfEditablePreview } from "@/components/pages/PdfEditablePreview";
import { PdfExportPreviewToolbar } from "@/components/pages/PdfExportPreviewToolbar";
import { PdfTemplatePicker } from "@/components/pages/PdfTemplatePicker";
import { PdfWordToolbar, type WordFormatState } from "@/components/pages/PdfWordToolbar";
import {
  LayoutTabPanel,
  QuestionsTabPanel,
  RealPdfPreviewPane,
  type DraftQuestion,
} from "@/components/pages/PdfExportEditorPanels";
import {
  DEFAULT_BLOCK_ALIGNS,
  DEFAULT_EXAM_HEADER,
  DEFAULT_WORD_FORMAT,
  DIFFICULTY_LABELS,
  buildDefaultFileName,
  buildDefaultFooterText,
  buildDefaultHeaderKicker,
  buildDefaultMetaLine,
  buildPdfExportPayload,
  cloneDraftQuestions,
  createDefaultCustomTexts,
  isAbortError,
  normalizeDownloadFileName,
  parseExportError,
  syncOfficialPageNote,
  triggerBlobDownload,
  validatePdfDraft,
  type AlignTarget,
  type BlockAligns,
  type CustomPdfTexts,
} from "@/lib/pdf-export-helpers";
import { plainTextToRichHtml, richHtmlToPlainText } from "@/lib/pdf-rich-text";
import { applyPdfTemplate, findPdfTemplate, type PdfTemplateId } from "@/lib/pdf-templates";
import { exportQuizPdf } from "@/lib/quiz-api";
import type {
  PdfAccentTheme,
  PdfExamHeaderOptions,
  PdfExportMode,
  PdfExportPayload,
  PdfFontScale,
  PdfHeaderAlign,
  PdfOptionLayout,
  QuizDetail,
} from "@/types/quiz";

interface PdfExportDialogProps {
  quiz: QuizDetail;
  initialMode: PdfExportMode;
  open: boolean;
  onOpenChange: (open: boolean) => void;
}

const SCALE_TO_PT: Record<PdfFontScale, number> = { SMALL: 9.5, MEDIUM: 10.5, LARGE: 11.5 };

export function PdfExportDialog({ quiz, initialMode, open, onOpenChange }: PdfExportDialogProps) {
  const initialCount = Math.max(1, quiz.questions.length);
  const [step, setStep] = useState<"templates" | "editor">("templates");
  const [hasEnteredEditor, setHasEnteredEditor] = useState(false);
  const [selectedTemplateId, setSelectedTemplateId] = useState<PdfTemplateId>("modern-indigo");
  const [mode, setMode] = useState<PdfExportMode>(initialMode);
  const [title, setTitle] = useState(() => plainTextToRichHtml(quiz.title));
  const [subtitle, setSubtitle] = useState("");
  const [subjectName, setSubjectName] = useState(quiz.subjectName);
  const [durationMinutes, setDurationMinutes] = useState(String(initialCount));
  const [durationTouched, setDurationTouched] = useState(false);
  const [showStudentInfo, setShowStudentInfo] = useState(initialMode === "blank");
  const [studentInfoTouched, setStudentInfoTouched] = useState(false);
  const [optionLayout, setOptionLayout] = useState<PdfOptionLayout>("AUTO");
  const [fontScale, setFontScale] = useState<PdfFontScale>("MEDIUM");
  const [accentTheme, setAccentTheme] = useState<PdfAccentTheme>("INDIGO");
  const [wordFormat, setWordFormat] = useState<WordFormatState>(DEFAULT_WORD_FORMAT);
  const [blockAligns, setBlockAligns] = useState<BlockAligns>(DEFAULT_BLOCK_ALIGNS);
  const [examHeader, setExamHeader] = useState<Required<PdfExamHeaderOptions>>(DEFAULT_EXAM_HEADER);
  const [leftNoteTouched, setLeftNoteTouched] = useState(false);
  const [activeTarget, setActiveTarget] = useState<AlignTarget>("title");
  const [showExplanation, setShowExplanation] = useState(true);
  const [showSourceReference, setShowSourceReference] = useState(true);
  const [showAnswerKeyTable, setShowAnswerKeyTable] = useState(true);
  const [showFooter, setShowFooter] = useState(true);
  const [fileName, setFileName] = useState(buildDefaultFileName(quiz.title, initialMode));
  const [fileNameTouched, setFileNameTouched] = useState(false);
  const [draftQuestions, setDraftQuestions] = useState<DraftQuestion[]>(() => cloneDraftQuestions(quiz));
  const [customTexts, setCustomTexts] = useState<CustomPdfTexts>(() =>
    createDefaultCustomTexts(quiz, initialMode, quiz.questions.length, String(initialCount)),
  );
  const [expandedQuestionId, setExpandedQuestionId] = useState<string | null>(null);
  const [activeTab, setActiveTab] = useState("layout");
  const [previewView, setPreviewView] = useState<"edit" | "pdf">("edit");
  const [previewUrl, setPreviewUrl] = useState<string | null>(null);
  const [previewLoading, setPreviewLoading] = useState(false);
  const [previewError, setPreviewError] = useState("");
  const [downloading, setDownloading] = useState(false);

  const previewUrlRef = useRef<string | null>(null);
  const lastBlobRef = useRef<Blob | null>(null);
  const lastRenderedKeyRef = useRef<string | null>(null);
  const requestIdRef = useRef(0);
  const abortRef = useRef<AbortController | null>(null);
  const prevPreviewViewRef = useRef<"edit" | "pdf">("edit");
  const wasOpenRef = useRef(false);
  const difficultyLabel = DIFFICULTY_LABELS[quiz.difficulty];

  const revokePreviewUrl = useCallback(() => {
    if (previewUrlRef.current) {
      URL.revokeObjectURL(previewUrlRef.current);
      previewUrlRef.current = null;
    }
    setPreviewUrl(null);
  }, []);

  useEffect(() => {
    if (open && !wasOpenRef.current) {
      const initialQuestions = cloneDraftQuestions(quiz);
      const defaultDuration = String(Math.max(1, initialQuestions.length));
      setStep("templates");
      setHasEnteredEditor(false);
      setSelectedTemplateId("modern-indigo");
      setMode(initialMode);
      setTitle(plainTextToRichHtml(quiz.title));
      setSubtitle("");
      setSubjectName(quiz.subjectName);
      setDurationMinutes(defaultDuration);
      setDurationTouched(false);
      setShowStudentInfo(initialMode === "blank");
      setStudentInfoTouched(false);
      setOptionLayout("AUTO");
      setFontScale("MEDIUM");
      setAccentTheme("INDIGO");
      setWordFormat(DEFAULT_WORD_FORMAT);
      setBlockAligns(DEFAULT_BLOCK_ALIGNS);
      setExamHeader(DEFAULT_EXAM_HEADER);
      setLeftNoteTouched(false);
      setActiveTarget("title");
      setShowExplanation(true);
      setShowSourceReference(true);
      setShowAnswerKeyTable(true);
      setShowFooter(true);
      setFileName(buildDefaultFileName(quiz.title, initialMode));
      setFileNameTouched(false);
      setDraftQuestions(initialQuestions);
      setCustomTexts(createDefaultCustomTexts(quiz, initialMode, initialQuestions.length, defaultDuration));
      setExpandedQuestionId(null);
      setActiveTab("layout");
      setPreviewView("edit");
      setPreviewError("");
      lastBlobRef.current = null;
      lastRenderedKeyRef.current = null;
      prevPreviewViewRef.current = "edit";
    }
    if (!open && wasOpenRef.current) {
      abortRef.current?.abort();
      abortRef.current = null;
      lastBlobRef.current = null;
      lastRenderedKeyRef.current = null;
      revokePreviewUrl();
    }
    wasOpenRef.current = open;
  }, [open, quiz, initialMode, revokePreviewUrl]);

  useEffect(() => () => {
    abortRef.current?.abort();
    if (previewUrlRef.current) {
      URL.revokeObjectURL(previewUrlRef.current);
      previewUrlRef.current = null;
    }
  }, []);

  const selectedQuestions = useMemo(() => draftQuestions.filter((item) => item.selected), [draftQuestions]);
  const validationError = useMemo(
    () => validatePdfDraft(selectedQuestions, durationMinutes),
    [selectedQuestions, durationMinutes],
  );
  const payload = useMemo<PdfExportPayload>(
    () =>
      buildPdfExportPayload({
        mode, title, subtitle, subjectName, durationMinutes, showStudentInfo, optionLayout,
        fontScale, accentTheme, wordFormat, blockAligns, showExplanation, showSourceReference,
        showAnswerKeyTable, showFooter,
        headerKicker: customTexts.headerKicker, metaLine: customTexts.metaLine,
        studentInfoText: customTexts.studentInfoText, questionPrefix: customTexts.questionPrefix,
        answerKeyTitle: customTexts.answerKeyTitle, footerText: customTexts.footerText,
        examHeader, selectedQuestions,
      }),
    [
      mode, title, subtitle, subjectName, durationMinutes, showStudentInfo, optionLayout,
      fontScale, accentTheme, wordFormat, blockAligns, showExplanation, showSourceReference,
      showAnswerKeyTable, showFooter, customTexts, examHeader, selectedQuestions,
    ],
  );
  const payloadKey = useMemo(() => JSON.stringify(payload), [payload]);

  const syncMetaIfUntouched = useCallback(
    (nextSubject: string, nextCount: number, nextDuration: string, nextMode: PdfExportMode) => {
      setCustomTexts((prev) =>
        prev.metaLineTouched
          ? prev
          : { ...prev, metaLine: buildDefaultMetaLine(nextSubject, difficultyLabel, nextCount, nextDuration, nextMode) },
      );
    },
    [difficultyLabel],
  );

  const fetchPreview = useCallback(
    async (targetPayload: PdfExportPayload, targetKey: string) => {
      abortRef.current?.abort();
      const controller = new AbortController();
      abortRef.current = controller;
      const currentRequestId = ++requestIdRef.current;
      setPreviewLoading(true);
      setPreviewError("");
      try {
        const blob = await exportQuizPdf(quiz.id, targetPayload, controller.signal);
        if (currentRequestId !== requestIdRef.current) return;
        const nextUrl = URL.createObjectURL(blob);
        if (previewUrlRef.current) URL.revokeObjectURL(previewUrlRef.current);
        previewUrlRef.current = nextUrl;
        lastBlobRef.current = blob;
        lastRenderedKeyRef.current = targetKey;
        setPreviewUrl(nextUrl);
      } catch (cause) {
        if (currentRequestId !== requestIdRef.current || isAbortError(cause)) return;
        setPreviewError(await parseExportError(cause));
      } finally {
        if (currentRequestId === requestIdRef.current) setPreviewLoading(false);
      }
    },
    [quiz.id],
  );

  useEffect(() => {
    if (!open || step !== "editor" || previewView !== "pdf") {
      prevPreviewViewRef.current = previewView;
      return;
    }
    const switchedToPdf = prevPreviewViewRef.current !== "pdf";
    prevPreviewViewRef.current = previewView;
    if (validationError) {
      abortRef.current?.abort();
      setPreviewLoading(false);
      setPreviewError(validationError);
      return;
    }
    if (lastRenderedKeyRef.current === payloadKey && previewUrlRef.current) {
      setPreviewError("");
      return;
    }
    const delay = switchedToPdf || !previewUrlRef.current ? 0 : 450;
    const timer = window.setTimeout(() => void fetchPreview(payload, payloadKey), delay);
    return () => window.clearTimeout(timer);
  }, [open, step, previewView, payload, payloadKey, validationError, fetchPreview]);

  function handleSelectTemplate(templateId: PdfTemplateId) {
    const applied = applyPdfTemplate(templateId, {
      quiz, mode, titleHtml: title, subjectName,
      questionCount: selectedQuestions.length, durationMinutes,
    });
    setSelectedTemplateId(templateId);
    setAccentTheme(applied.accentTheme);
    setOptionLayout(applied.optionLayout);
    setFontScale(applied.fontScale);
    setShowStudentInfo(applied.showStudentInfo);
    setStudentInfoTouched(false);
    setWordFormat(applied.wordFormat);
    setBlockAligns(applied.blockAligns);
    setCustomTexts(applied.customTexts);
    setTitle(applied.titleHtml);
    setSubtitle(applied.subtitle);
    setExamHeader(applied.examHeader);
    setLeftNoteTouched(false);
    if (!fileNameTouched) {
      setFileName(buildDefaultFileName(applied.titleHtml || quiz.title, mode));
    }
    setActiveTarget("title");
    setHasEnteredEditor(true);
    setPreviewView("edit");
    setStep("editor");
  }

  function handleModeChange(nextMode: PdfExportMode) {
    setMode(nextMode);
    if (!studentInfoTouched) setShowStudentInfo(nextMode === "blank");
    if (!fileNameTouched) setFileName(buildDefaultFileName(title || quiz.title, nextMode));
    setCustomTexts((prev) => ({
      ...prev,
      headerKicker: prev.headerKickerTouched ? prev.headerKicker : buildDefaultHeaderKicker(nextMode),
      metaLine: prev.metaLineTouched
        ? prev.metaLine
        : buildDefaultMetaLine(subjectName, difficultyLabel, selectedQuestions.length, durationMinutes, nextMode),
      footerText: prev.footerTextTouched ? prev.footerText : buildDefaultFooterText(title, nextMode),
    }));
  }

  function handleTitleChange(nextTitleHtml: string) {
    setTitle(nextTitleHtml);
    if (!fileNameTouched) setFileName(buildDefaultFileName(nextTitleHtml || quiz.title, mode));
    setCustomTexts((prev) =>
      prev.footerTextTouched ? prev : { ...prev, footerText: buildDefaultFooterText(nextTitleHtml, mode) },
    );
  }

  const handlePageCountChange = useCallback(
    (pageCount: number) => {
      if (leftNoteTouched) return;
      setExamHeader((prev) => {
        const synced = syncOfficialPageNote(prev.leftNote, pageCount);
        return synced === prev.leftNote ? prev : { ...prev, leftNote: synced };
      });
    },
    [leftNoteTouched],
  );

  function handleWordFormatChange(patch: Partial<WordFormatState>) {
    setWordFormat((prev) => ({ ...prev, ...patch }));
    if (patch.bodyFontSize !== undefined) {
      if (patch.bodyFontSize <= 9.5) setFontScale("SMALL");
      else if (patch.bodyFontSize >= 11.5) setFontScale("LARGE");
      else setFontScale("MEDIUM");
    }
    if (patch.headerStyle === "OFFICIAL") {
      setExamHeader((prev) =>
        richHtmlToPlainText(prev.leftOrg).trim() || richHtmlToPlainText(prev.leftBadge).trim()
          ? prev
          : { ...prev, leftOrg: "<b>SỞ GIÁO DỤC VÀ ĐÀO TẠO</b>", leftBadge: "ĐỀ CHÍNH THỨC", leftBadgeStyle: "BOXED" },
      );
    } else if (patch.headerStyle === "SCHOOL_FORM") {
      setExamHeader((prev) => ({ ...prev, studentInfoStyle: "SCORE_TABLE" }));
      setShowStudentInfo(true);
    }
  }

  function resolveActiveAlign(): { align: PdfHeaderAlign; label: string } {
    if (activeTarget.startsWith("question:")) {
      const qIdx = selectedQuestions.findIndex((item) => item.id === activeTarget.slice(9));
      return {
        align: qIdx >= 0 ? selectedQuestions[qIdx].align : "LEFT",
        label: qIdx >= 0 ? `${customTexts.questionPrefix.trim() || "Câu"} ${qIdx + 1}` : "Câu hỏi",
      };
    }
    const labels: Record<Exclude<AlignTarget, `question:${string}`>, string> = {
      kicker: "Nhãn đầu đề", title: "Tiêu đề", subtitle: "Phụ đề",
      meta: "Thông tin đề", studentInfo: "Họ tên", answerKey: "Bảng đáp án",
    };
    return { align: blockAligns[activeTarget], label: labels[activeTarget] };
  }

  function handleActiveAlignChange(nextAlign: PdfHeaderAlign) {
    if (activeTarget.startsWith("question:")) {
      patchQuestion(activeTarget.slice(9), { align: nextAlign });
      return;
    }
    setBlockAligns((prev) => ({ ...prev, [activeTarget]: nextAlign }));
  }

  function updateQuestions(updater: (prev: DraftQuestion[]) => DraftQuestion[]) {
    setDraftQuestions((prev) => {
      const next = updater(prev);
      const count = next.filter((item) => item.selected).length;
      const nextDuration = !durationTouched && count > 0 ? String(count) : durationMinutes;
      if (!durationTouched && count > 0) setDurationMinutes(nextDuration);
      syncMetaIfUntouched(subjectName, count, nextDuration, mode);
      return next;
    });
  }

  function moveQuestion(index: number, direction: -1 | 1) {
    updateQuestions((prev) => {
      const targetIndex = index + direction;
      if (targetIndex < 0 || targetIndex >= prev.length) return prev;
      const copy = [...prev];
      [copy[index], copy[targetIndex]] = [copy[targetIndex], copy[index]];
      return copy;
    });
  }

  function patchQuestion(id: string, patch: Partial<DraftQuestion>) {
    updateQuestions((prev) => prev.map((item) => (item.id === id ? { ...item, ...patch } : item)));
  }

  function patchQuestionOption(id: string, key: "A" | "B" | "C" | "D", value: string) {
    updateQuestions((prev) =>
      prev.map((item) => (item.id === id ? { ...item, options: { ...item.options, [key]: value } } : item)),
    );
  }

  async function handleDownload() {
    if (validationError) {
      setPreviewError(validationError);
      return;
    }
    const downloadName = normalizeDownloadFileName(fileName, title || quiz.title, mode);
    if (lastRenderedKeyRef.current === payloadKey && lastBlobRef.current) {
      triggerBlobDownload(lastBlobRef.current, downloadName);
      return;
    }
    setDownloading(true);
    setPreviewError("");
    try {
      const blob = await exportQuizPdf(quiz.id, payload);
      lastBlobRef.current = blob;
      lastRenderedKeyRef.current = payloadKey;
      const nextUrl = URL.createObjectURL(blob);
      if (previewUrlRef.current) URL.revokeObjectURL(previewUrlRef.current);
      previewUrlRef.current = nextUrl;
      setPreviewUrl(nextUrl);
      triggerBlobDownload(blob, downloadName);
    } catch (cause) {
      setPreviewError(await parseExportError(cause));
    } finally {
      setDownloading(false);
    }
  }

  const activeAlignInfo = resolveActiveAlign();
  const activeTemplate = findPdfTemplate(selectedTemplateId);

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="flex h-[92vh] w-[96vw] max-w-[1360px] flex-col gap-0 overflow-hidden p-0">
        <DialogHeader className="shrink-0 border-b px-5 py-3.5 pr-12 text-left">
          <div className="flex flex-wrap items-center gap-2.5">
            <DialogTitle className="flex items-center gap-2 text-base font-semibold text-ink">
              <FileText className="size-4 text-primary" />
              Xem trước & tùy chỉnh xuất PDF
            </DialogTitle>
            <span className="rounded-full bg-muted px-2.5 py-0.5 text-xs font-medium text-muted-foreground">
              {selectedQuestions.length}/{draftQuestions.length} câu hỏi
            </span>
            {step === "editor" && (
              <Button
                type="button"
                size="sm"
                variant="outline"
                className="h-7 px-2.5 text-xs"
                onClick={() => setStep("templates")}
              >
                <LayoutTemplate className="size-3.5" />
                Đổi mẫu: {activeTemplate.name}
              </Button>
            )}
          </div>
          <DialogDescription className="text-xs text-muted-foreground">
            {step === "templates"
              ? "Chọn nhanh một mẫu đề chuyên nghiệp, sau đó tinh chỉnh trực tiếp nội dung và định dạng kiểu Word."
              : "Định dạng chữ như Word, căn lề riêng từng dòng và chỉnh sửa trực tiếp trên trang A4 trước khi tải PDF."}
          </DialogDescription>
        </DialogHeader>

        {step === "templates" ? (
          <PdfTemplatePicker
            mode={mode}
            selectedTemplateId={selectedTemplateId}
            canReturnToEditor={hasEnteredEditor}
            onModeChange={handleModeChange}
            onSelectTemplate={handleSelectTemplate}
            onReturnToEditor={() => setStep("editor")}
          />
        ) : (
          <div className="grid min-h-0 flex-1 grid-cols-1 lg:grid-cols-[400px_1fr]">
            <div className="flex min-h-0 flex-col border-b bg-background lg:border-b-0 lg:border-r">
              <Tabs value={activeTab} onValueChange={setActiveTab} className="flex min-h-0 flex-1 flex-col">
                <div className="shrink-0 border-b px-4 py-2.5">
                  <TabsList className="grid w-full grid-cols-2">
                    <TabsTrigger value="layout">Bố cục & Đầu đề</TabsTrigger>
                    <TabsTrigger value="questions">
                      Câu hỏi ({selectedQuestions.length}/{draftQuestions.length})
                    </TabsTrigger>
                  </TabsList>
                </div>
                <TabsContent value="layout" className="mt-0 min-h-0 flex-1 overflow-y-auto p-4">
                  <LayoutTabPanel
                    mode={mode} title={title} subtitle={subtitle} subjectName={subjectName}
                    durationMinutes={durationMinutes} questionPrefix={customTexts.questionPrefix}
                    optionLayout={optionLayout} fontScale={fontScale} accentTheme={accentTheme}
                    showStudentInfo={showStudentInfo} showFooter={showFooter}
                    showExplanation={showExplanation} showSourceReference={showSourceReference}
                    showAnswerKeyTable={showAnswerKeyTable} fileName={fileName}
                    onModeChange={handleModeChange} onTitleChange={handleTitleChange}
                    onSubtitleChange={setSubtitle}
                    onSubjectNameChange={(v) => { setSubjectName(v); syncMetaIfUntouched(v, selectedQuestions.length, durationMinutes, mode); }}
                    onDurationChange={(v) => { setDurationTouched(true); setDurationMinutes(v); syncMetaIfUntouched(subjectName, selectedQuestions.length, v, mode); }}
                    onQuestionPrefixChange={(v) => setCustomTexts((p) => ({ ...p, questionPrefix: v }))}
                    onResetCustomTexts={() => handleSelectTemplate(selectedTemplateId)}
                    onOptionLayoutChange={setOptionLayout}
                    onFontScaleChange={(s) => { setFontScale(s); setWordFormat((p) => ({ ...p, bodyFontSize: SCALE_TO_PT[s] })); }}
                    onAccentThemeChange={setAccentTheme}
                    onShowStudentInfoChange={(c) => { setStudentInfoTouched(true); setShowStudentInfo(c); }}
                    onShowFooterChange={setShowFooter} onShowExplanationChange={setShowExplanation}
                    onShowSourceReferenceChange={setShowSourceReference} onShowAnswerKeyTableChange={setShowAnswerKeyTable}
                    onFileNameChange={(v) => { setFileNameTouched(true); setFileName(v); }}
                  />
                </TabsContent>
                <TabsContent value="questions" className="mt-0 flex min-h-0 flex-1 flex-col">
                  <QuestionsTabPanel
                    draftQuestions={draftQuestions} expandedQuestionId={expandedQuestionId}
                    onToggleSelectAll={() => {
                      const allSelected = draftQuestions.every((item) => item.selected);
                      updateQuestions((prev) => prev.map((item) => ({ ...item, selected: !allSelected })));
                    }}
                    onShuffle={() => updateQuestions((prev) => {
                      const copy = [...prev];
                      for (let i = copy.length - 1; i > 0; i--) {
                        const j = Math.floor(Math.random() * (i + 1));
                        [copy[i], copy[j]] = [copy[j], copy[i]];
                      }
                      return copy;
                    })}
                    onReset={() => {
                      const restored = cloneDraftQuestions(quiz);
                      const nextDuration = !durationTouched ? String(Math.max(1, restored.length)) : durationMinutes;
                      setDraftQuestions(restored);
                      setExpandedQuestionId(null);
                      if (!durationTouched) setDurationMinutes(nextDuration);
                      syncMetaIfUntouched(subjectName, restored.length, nextDuration, mode);
                    }}
                    onMoveQuestion={moveQuestion}
                    onToggleExpand={(id) => setExpandedQuestionId((curr) => (curr === id ? null : id))}
                    onPatchQuestion={patchQuestion} onPatchOption={patchQuestionOption}
                  />
                </TabsContent>
              </Tabs>
            </div>

            <div className="flex min-h-0 flex-col bg-muted/40">
              <PdfExportPreviewToolbar
                previewView={previewView} validationError={validationError}
                previewLoading={previewLoading} previewError={previewError}
                previewUrl={previewUrl} downloading={downloading}
                onViewChange={setPreviewView} onRefresh={() => void fetchPreview(payload, payloadKey)}
                onOpenNewTab={() => { if (previewUrl) window.open(previewUrl, "_blank", "noopener,noreferrer"); }}
                onDownload={() => void handleDownload()}
              />
              {previewView === "edit" && (
                <PdfWordToolbar
                  format={wordFormat}
                  studentInfoStyle={examHeader.studentInfoStyle}
                  activeAlign={activeAlignInfo.align}
                  activeAlignLabel={activeAlignInfo.label}
                  onFormatChange={handleWordFormatChange}
                  onStudentInfoStyleChange={(style) =>
                    setExamHeader((prev) => ({ ...prev, studentInfoStyle: style }))
                  }
                  onAlignChange={handleActiveAlignChange}
                />
              )}
              <div className="relative min-h-0 flex-1">
                {previewView === "edit" ? (
                  <PdfEditablePreview
                    mode={mode} headerKicker={customTexts.headerKicker} title={title}
                    subtitle={subtitle} metaLine={customTexts.metaLine}
                    studentInfoText={customTexts.studentInfoText} questionPrefix={customTexts.questionPrefix}
                    answerKeyTitle={customTexts.answerKeyTitle} footerText={customTexts.footerText}
                    showStudentInfo={showStudentInfo} optionLayout={optionLayout}
                    accentTheme={accentTheme} wordFormat={wordFormat} blockAligns={blockAligns}
                    examHeader={examHeader}
                    showExplanation={showExplanation} showSourceReference={showSourceReference}
                    showAnswerKeyTable={showAnswerKeyTable} showFooter={showFooter}
                    draftQuestions={draftQuestions} onFocusTarget={setActiveTarget}
                    onPageCountChange={handlePageCountChange}
                    onHeaderKickerChange={(v) => setCustomTexts((p) => ({ ...p, headerKicker: v, headerKickerTouched: true }))}
                    onTitleChange={handleTitleChange} onSubtitleChange={setSubtitle}
                    onMetaLineChange={(v) => setCustomTexts((p) => ({ ...p, metaLine: v, metaLineTouched: true }))}
                    onStudentInfoTextChange={(v) => setCustomTexts((p) => ({ ...p, studentInfoText: v }))}
                    onExamHeaderChange={(patch) => {
                      if (patch.leftNote !== undefined) setLeftNoteTouched(true);
                      setExamHeader((prev) => ({ ...prev, ...patch }));
                    }}
                    onAnswerKeyTitleChange={(v) => setCustomTexts((p) => ({ ...p, answerKeyTitle: v }))}
                    onFooterTextChange={(v) => setCustomTexts((p) => ({ ...p, footerText: v, footerTextTouched: true }))}
                    onPatchQuestion={patchQuestion} onPatchOption={patchQuestionOption} onMoveQuestion={moveQuestion}
                  />
                ) : (
                  <RealPdfPreviewPane
                    previewUrl={previewUrl} previewLoading={previewLoading}
                    previewError={previewError} validationError={validationError}
                    onRetry={() => void fetchPreview(payload, payloadKey)}
                  />
                )}
              </div>
            </div>
          </div>
        )}
      </DialogContent>
    </Dialog>
  );
}
