import { useCallback, useEffect, useRef, useState, type MouseEvent } from "react";
import { useNavigate } from "@tanstack/react-router";
import { AlertCircle, Check, ChevronLeft, ChevronRight, Clock3, LoaderCircle, Wifi, WifiOff } from "lucide-react";
import { AlertDialog, AlertDialogAction, AlertDialogCancel, AlertDialogContent, AlertDialogDescription, AlertDialogFooter, AlertDialogHeader, AlertDialogTitle } from "@/components/ui/alert-dialog";
import { Button } from "@/components/ui/button";
import { MathFigure } from "@/components/ui/MathFigure";
import { MathText } from "@/components/ui/MathText";
import { PageLayout, SectionCard } from "@/components/layout/PageLayout";
import { extractApiError } from "@/lib/api-client";
import { fetchAttempt, saveAttemptAnswers, submitAttempt } from "@/lib/attempt-api";
import type { Attempt, AttemptCache } from "@/types/attempt";

type SyncState = "synced" | "pending" | "offline" | "error";
type OptionKey = "A" | "B" | "C" | "D";
const optionKeys: OptionKey[] = ["A", "B", "C", "D"];

export function ExamTakingPage({ attemptId }: { attemptId: string }) {
  const navigate = useNavigate();
  const [attempt, setAttempt] = useState<Attempt | null>(null);
  const [answers, setAnswers] = useState<AttemptCache["answers"]>({});
  const [currentIndex, setCurrentIndex] = useState(0);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState("");
  const [syncState, setSyncState] = useState<SyncState>("synced");
  const [online, setOnline] = useState(true);
  const [syncVersion, setSyncVersion] = useState(0);
  const [remainingSeconds, setRemainingSeconds] = useState<number | null>(null);
  const [submitOpen, setSubmitOpen] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [submitError, setSubmitError] = useState("");
  const submitLock = useRef(false);
  const dirtyRef = useRef(false);
  const versionRef = useRef(0);
  const storageKey = `attempt:${attemptId}`;

  const goToResult = useCallback(async () => {
    await navigate({ to: "/attempts/$id/result", params: { id: attemptId } });
  }, [attemptId, navigate]);

  const readCache = useCallback((): AttemptCache | null => {
    try {
      const value: unknown = JSON.parse(localStorage.getItem(storageKey) ?? "null");
      if (!isAttemptCache(value)) return null;
      const cache = value;
      return cache.attempt?.attempt_id === attemptId && Array.isArray(cache.attempt.questions) ? cache : null;
    } catch {
      return null;
    }
  }, [attemptId, storageKey]);

  const load = useCallback(async () => {
    setLoading(true);
    setLoadError("");
    try {
      const remote = await fetchAttempt(attemptId);
      if (remote.status !== "IN_PROGRESS") {
        localStorage.removeItem(storageKey);
        await goToResult();
        return;
      }
      const cache = readCache();
      const remoteAnswers = Object.fromEntries(remote.questions.map((question) => [question.attempt_answer_id, question.selected_option]));
      const restoredAnswers = cache?.dirty ? { ...remoteAnswers, ...cache.answers } : remoteAnswers;
      setAttempt(remote);
      setAnswers(restoredAnswers);
      setCurrentIndex(Math.min(cache?.currentIndex ?? 0, Math.max(remote.questions.length - 1, 0)));
      dirtyRef.current = Boolean(cache?.dirty);
      setSyncState(cache?.dirty ? "pending" : "synced");
      if (cache?.dirty) setSyncVersion((value) => value + 1);
    } catch (cause) {
      const cache = readCache();
      if (cache?.attempt.status === "IN_PROGRESS") {
        setAttempt(cache.attempt);
        setAnswers(cache.answers);
        setCurrentIndex(Math.min(cache.currentIndex, Math.max(cache.attempt.questions.length - 1, 0)));
        dirtyRef.current = cache.dirty;
        setSyncState(navigator.onLine ? "error" : "offline");
        setLoadError("Không kết nối được máy chủ. Đang hiển thị bản làm bài đã lưu trên thiết bị.");
      } else {
        setLoadError(extractApiError(cause).message);
      }
    } finally {
      setLoading(false);
    }
  }, [attemptId, goToResult, readCache, storageKey]);

  useEffect(() => { void load(); }, [load]);

  useEffect(() => {
    setOnline(navigator.onLine);
    const handleOnline = () => { setOnline(true); if (dirtyRef.current) setSyncState("pending"); };
    const handleOffline = () => { setOnline(false); if (dirtyRef.current) setSyncState("offline"); };
    window.addEventListener("online", handleOnline);
    window.addEventListener("offline", handleOffline);
    return () => {
      window.removeEventListener("online", handleOnline);
      window.removeEventListener("offline", handleOffline);
    };
  }, []);

  useEffect(() => {
    if (!attempt) return;
    const cache: AttemptCache = { attempt, answers, currentIndex, dirty: dirtyRef.current };
    try { localStorage.setItem(storageKey, JSON.stringify(cache)); } catch { /* Storage may be disabled or full; server sync still works. */ }
  }, [attempt, answers, currentIndex, storageKey, syncVersion]);

  useEffect(() => {
    if (!attempt || !dirtyRef.current) return;
    if (!online) { setSyncState("offline"); return; }
    const version = versionRef.current;
    const timeout = window.setTimeout(() => {
      setSyncState("pending");
      void saveAttemptAnswers(attemptId, attempt.questions.map((question) => ({
        question_id: question.question_id,
        attempt_answer_id: question.attempt_answer_id,
        selected_option: answers[question.attempt_answer_id] ?? null,
      }))).then(() => {
        if (versionRef.current === version) {
          dirtyRef.current = false;
          setSyncState("synced");
          setSyncVersion((value) => value + 1);
        }
      }).catch(() => {
        setSyncState(navigator.onLine ? "error" : "offline");
      });
    }, 300);
    return () => window.clearTimeout(timeout);
  }, [answers, attempt, attemptId, online, syncVersion]);

  const doSubmit = useCallback(async () => {
    if (submitLock.current || !attempt || !online) return;
    submitLock.current = true;
    setSubmitting(true);
    setSubmitError("");
    const expired = Date.parse(attempt.deadline_at) - Date.now() <= 0;
    try {
      if (dirtyRef.current && !expired) {
        try {
          await saveAttemptAnswers(attemptId, attempt.questions.map((question) => ({
            question_id: question.question_id,
            attempt_answer_id: question.attempt_answer_id,
            selected_option: answers[question.attempt_answer_id] ?? null,
          })));
          dirtyRef.current = false;
          setSyncState("synced");
          setSyncVersion((value) => value + 1);
        } catch (cause) {
          if (Date.parse(attempt.deadline_at) - Date.now() > 0) throw cause;
        }
      }
      await submitAttempt(attemptId);
      localStorage.removeItem(storageKey);
      await goToResult();
    } catch (cause) {
      setSubmitError(extractApiError(cause).message);
      submitLock.current = false;
      setSubmitting(false);
    }
  }, [answers, attempt, attemptId, goToResult, online, storageKey]);

  useEffect(() => {
    if (!attempt || attempt.status !== "IN_PROGRESS") return;
    const updateClock = () => {
      const seconds = Math.max(0, Math.ceil((Date.parse(attempt.deadline_at) - Date.now()) / 1000));
      setRemainingSeconds(seconds);
      if (seconds === 0 && navigator.onLine) void doSubmit();
    };
    updateClock();
    const timer = window.setInterval(updateClock, 1000);
    return () => window.clearInterval(timer);
  }, [attempt, doSubmit]);

  function chooseAnswer(questionId: string, selected: OptionKey) {
    const nextValue = answers[questionId] === selected ? null : selected;
    const nextAnswers = { ...answers, [questionId]: nextValue };
    dirtyRef.current = true;
    versionRef.current += 1;
    setSyncState(online ? "pending" : "offline");
    setSyncVersion((value) => value + 1);
    setAnswers(nextAnswers);
    if (attempt) {
      try { localStorage.setItem(storageKey, JSON.stringify({ attempt, answers: nextAnswers, currentIndex, dirty: true } satisfies AttemptCache)); }
      catch { /* Storage may be disabled or full; server sync still works. */ }
    }
  }

  async function confirmSubmit(event: MouseEvent<HTMLButtonElement>) {
    event.preventDefault();
    await doSubmit();
  }

  if (loading) return <PageLayout title="Đang khôi phục bài thi" description="Đang tải câu hỏi và đáp án đã đồng bộ."><SectionCard className="flex items-center justify-center gap-2 py-14 text-sm text-muted-foreground"><LoaderCircle className="size-4 animate-spin" /> Đang tải bài thi…</SectionCard></PageLayout>;
  if (!attempt) return <PageLayout title="Không tải được bài thi" description="Không thể khôi phục lượt thi hiện tại."><SectionCard><p role="alert" className="text-sm text-destructive">{loadError}</p><Button className="mt-4" onClick={() => void load()}>Thử kết nối lại</Button></SectionCard></PageLayout>;

  const question = attempt.questions[currentIndex];
  const answeredCount = Object.values(answers).filter(Boolean).length;
  const clockText = remainingSeconds === null ? "--:--" : `${Math.floor(remainingSeconds / 60).toString().padStart(2, "0")}:${(remainingSeconds % 60).toString().padStart(2, "0")}`;
  const syncLabel: Record<SyncState, string> = { synced: "Đã đồng bộ", pending: "Chưa đồng bộ", offline: "Mất kết nối · Chưa đồng bộ", error: "Chưa đồng bộ · Thử lại" };

  return (
    <PageLayout title="Làm bài thi" description={`${attempt.total_questions} câu hỏi · Thời gian tính theo hạn máy chủ`}
      action={<span className={`inline-flex items-center gap-2 rounded-xl px-3 py-2 text-sm font-semibold ${remainingSeconds !== null && remainingSeconds < 60 ? "bg-destructive/10 text-destructive" : "bg-warning-soft text-warning"}`}><Clock3 className="size-4" />{clockText}</span>}>
      {loadError && <SectionCard className="flex items-start gap-2 border border-warning/30 bg-warning-soft/40 text-sm"><AlertCircle className="mt-0.5 size-4 shrink-0 text-warning" /><p>{loadError}</p></SectionCard>}
      <SectionCard className="flex flex-wrap items-center justify-between gap-3 py-3">
        <div className={`inline-flex items-center gap-2 text-sm ${syncState === "synced" ? "text-success" : syncState === "error" ? "text-destructive" : "text-warning"}`}>
          {syncState === "synced" ? <Wifi className="size-4" /> : <WifiOff className="size-4" />}{syncLabel[syncState]}
        </div>
        <p className="text-xs text-muted-foreground">{answeredCount} / {attempt.questions.length} câu đã chọn</p>
      </SectionCard>

      <div className="grid gap-5 xl:grid-cols-[minmax(0,1fr)_300px]">
        <div className="space-y-4">
          {question ? <SectionCard className="min-h-[420px]">
            <div className="flex items-center justify-between gap-3"><p className="text-xs font-semibold uppercase tracking-wide text-primary">Câu {currentIndex + 1} / {attempt.questions.length}</p><span className="text-xs text-muted-foreground">{answers[question.attempt_answer_id] ? "Đã chọn đáp án" : "Chưa trả lời"}</span></div>
            <h2 className="mt-5 text-xl font-semibold leading-8 text-ink"><MathText text={question.question_text} /></h2>
            <MathFigure figure={question.figure} />
            <div className="mt-6 space-y-3">{optionKeys.map((key) => {
              const selected = answers[question.attempt_answer_id] === key;
              return <button key={key} type="button" aria-pressed={selected} onClick={() => chooseAnswer(question.attempt_answer_id, key)} className={`flex w-full items-center gap-3 rounded-2xl border p-4 text-left transition ${selected ? "border-primary bg-accent/50 ring-2 ring-primary/10" : "border-border hover:border-primary/40 hover:bg-muted/40"}`}><span className={`grid size-9 shrink-0 place-items-center rounded-xl text-sm font-semibold ${selected ? "bg-primary text-primary-foreground" : "bg-muted text-muted-foreground"}`}>{key}</span><span className="flex-1 text-sm text-ink"><MathText text={question.options[key]} /></span>{selected && <Check className="size-5 text-primary" />}</button>;
            })}</div>
            <div className="mt-8 flex justify-between border-t pt-4"><Button variant="outline" onClick={() => setCurrentIndex((value) => Math.max(0, value - 1))} disabled={currentIndex === 0}><ChevronLeft /> Câu trước</Button><Button variant="outline" onClick={() => setCurrentIndex((value) => Math.min(attempt.questions.length - 1, value + 1))} disabled={currentIndex >= attempt.questions.length - 1}>Câu tiếp <ChevronRight /></Button></div>
          </SectionCard> : <SectionCard><p>Không có câu hỏi trong lượt thi.</p></SectionCard>}
        </div>

        <aside className="space-y-4">
          <SectionCard><div className="flex items-center justify-between"><h2 className="font-semibold text-ink">Danh sách câu hỏi</h2><span className="text-xs text-muted-foreground">{answeredCount}/{attempt.questions.length}</span></div>
            <div className="mt-4 grid grid-cols-5 gap-2">{attempt.questions.map((item, index) => {
              const active = currentIndex === index;
              const answered = Boolean(answers[item.attempt_answer_id]);
              return <button key={item.attempt_answer_id} type="button" aria-label={`Câu ${index + 1}${answered ? ", đã chọn" : ", chưa làm"}`} aria-current={active ? "step" : undefined} onClick={() => setCurrentIndex(index)} className={`grid aspect-square place-items-center rounded-xl text-sm font-semibold ${active ? "bg-primary text-primary-foreground ring-2 ring-primary/20" : answered ? "bg-success-soft text-success" : "bg-muted text-muted-foreground"}`}>{index + 1}</button>;
            })}</div>
            <div className="mt-4 space-y-2 border-t pt-4 text-xs text-muted-foreground"><p className="flex items-center gap-2"><span className="size-2.5 rounded-full bg-primary" /> Đang xem</p><p className="flex items-center gap-2"><span className="size-2.5 rounded-full bg-success" /> Đã chọn</p><p className="flex items-center gap-2"><span className="size-2.5 rounded-full bg-muted-foreground/30" /> Chưa làm</p></div>
          </SectionCard>
          <SectionCard className="space-y-3"><p className="text-sm text-muted-foreground">Đáp án được lưu trên thiết bị và đồng bộ lên máy chủ khi có mạng.</p>{submitError && <p role="alert" className="text-sm text-destructive">{submitError}</p>}<Button className="w-full" onClick={() => { setSubmitError(""); setSubmitOpen(true); }} disabled={!online || submitting}>{submitting ? <LoaderCircle className="animate-spin" /> : null}Nộp bài</Button></SectionCard>
        </aside>
      </div>

      <AlertDialog open={submitOpen} onOpenChange={(open) => { if (!submitting) setSubmitOpen(open); }}>
        <AlertDialogContent><AlertDialogHeader><AlertDialogTitle>Xác nhận nộp bài?</AlertDialogTitle><AlertDialogDescription>Bạn đã chọn đáp án cho {answeredCount} / {attempt.questions.length} câu. Câu chưa trả lời sẽ được tính sai.</AlertDialogDescription></AlertDialogHeader>
          {submitError && <p role="alert" className="text-sm text-destructive">{submitError}</p>}
          <AlertDialogFooter><AlertDialogCancel disabled={submitting}>Tiếp tục làm bài</AlertDialogCancel><AlertDialogAction asChild><Button disabled={submitting || !online} onClick={(event) => void confirmSubmit(event)}>{submitting ? <LoaderCircle className="animate-spin" /> : null}Nộp bài</Button></AlertDialogAction></AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </PageLayout>
  );
}

function isAttemptCache(value: unknown): value is AttemptCache {
  if (!isRecord(value) || !isRecord(value["attempt"]) || !isRecord(value["answers"])) return false;
  return typeof value["currentIndex"] === "number"
    && typeof value["dirty"] === "boolean"
    && typeof value["attempt"]["attempt_id"] === "string"
    && Array.isArray(value["attempt"]["questions"]);
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}
