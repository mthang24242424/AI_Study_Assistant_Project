import { useEffect, useState, type FormEvent } from "react";
import { ArrowLeftRight, LoaderCircle, Plus } from "lucide-react";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import type { DocumentWithSubject } from "@/components/pages/DocumentDialogs";
import type { Subject } from "@/types/subject";

export function DocumentMoveSubjectDialog({
  moving,
  subjects,
  busy,
  error,
  onCancel,
  onConfirm,
  onCreateSubject,
}: {
  moving: DocumentWithSubject | null;
  subjects: Subject[];
  busy: boolean;
  error: string;
  onCancel: () => void;
  onConfirm: (targetSubjectId: string) => void | Promise<void>;
  onCreateSubject: (name: string) => Promise<Subject>;
}) {
  const [selectedSubjectId, setSelectedSubjectId] = useState("");
  const [creating, setCreating] = useState(false);
  const [newName, setNewName] = useState("");
  const [createBusy, setCreateBusy] = useState(false);
  const [localError, setLocalError] = useState("");

  useEffect(() => {
    if (moving) {
      setSelectedSubjectId(moving.subject_id);
      setCreating(false);
      setNewName("");
      setLocalError("");
    }
  }, [moving]);

  async function handleCreate(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const trimmed = newName.trim();
    if (!trimmed) return;
    setCreateBusy(true);
    setLocalError("");
    try {
      const created = await onCreateSubject(trimmed);
      setSelectedSubjectId(created.id);
      setNewName("");
      setCreating(false);
    } catch (cause) {
      setLocalError(cause instanceof Error ? cause.message : "Không thể tạo môn học mới.");
    } finally {
      setCreateBusy(false);
    }
  }

  const unchanged = !selectedSubjectId || selectedSubjectId === moving?.subject_id;
  const displayError = localError || error;

  return (
    <Dialog
      open={Boolean(moving)}
      onOpenChange={(open) => {
        if (!open && !busy && !createBusy) onCancel();
      }}
    >
      <DialogContent className="sm:max-w-md">
        <DialogHeader>
          <DialogTitle className="flex items-center gap-2">
            <ArrowLeftRight className="size-4 text-primary" />
            Đổi môn học
          </DialogTitle>
          <DialogDescription>
            Chuyển tài liệu “{moving?.title}” sang môn học phù hợp hơn.
          </DialogDescription>
        </DialogHeader>

        {creating ? (
          <form onSubmit={(event) => void handleCreate(event)} className="space-y-4">
            <label className="block space-y-1.5 text-sm">
              <span className="font-medium text-ink">Tên môn học mới</span>
              <input
                value={newName}
                onChange={(event) => setNewName(event.target.value)}
                placeholder="VD: Kỹ năng giao tiếp"
                maxLength={100}
                required
                className="h-10 w-full rounded-xl border bg-background px-3 text-sm text-ink outline-none focus:border-primary"
              />
            </label>
            {displayError && (
              <p role="alert" className="text-sm text-destructive">
                {displayError}
              </p>
            )}
            <DialogFooter>
              <Button
                type="button"
                variant="outline"
                disabled={createBusy}
                onClick={() => {
                  setCreating(false);
                  setLocalError("");
                }}
              >
                Quay lại
              </Button>
              <Button type="submit" disabled={createBusy || !newName.trim()}>
                {createBusy ? <LoaderCircle className="animate-spin" /> : <Plus />}
                {createBusy ? "Đang tạo…" : "Tạo môn học"}
              </Button>
            </DialogFooter>
          </form>
        ) : (
          <div className="space-y-4">
            <div className="space-y-1.5">
              <div className="flex items-center justify-between gap-2">
                <label htmlFor="move-subject-select" className="text-sm font-medium text-ink">
                  Chọn môn học đích
                </label>
                <button
                  type="button"
                  disabled={busy}
                  onClick={() => {
                    setCreating(true);
                    setLocalError("");
                  }}
                  className="inline-flex items-center gap-1 text-xs font-medium text-primary hover:underline"
                >
                  <Plus className="size-3.5" /> Tạo môn học mới
                </button>
              </div>
              <select
                id="move-subject-select"
                aria-label="Chọn môn học đích"
                value={selectedSubjectId}
                onChange={(event) => setSelectedSubjectId(event.target.value)}
                disabled={busy}
                className="h-10 w-full rounded-xl border bg-background px-3 text-sm text-ink"
              >
                {subjects.map((subject) => (
                  <option key={subject.id} value={subject.id}>
                    {subject.name}
                    {subject.id === moving?.subject_id ? " (hiện tại)" : ""}
                  </option>
                ))}
              </select>
            </div>
            {displayError && (
              <p role="alert" className="text-sm text-destructive">
                {displayError}
              </p>
            )}
            <DialogFooter>
              <Button type="button" variant="outline" disabled={busy} onClick={onCancel}>
                Hủy
              </Button>
              <Button
                type="button"
                disabled={busy || unchanged}
                onClick={() => void onConfirm(selectedSubjectId)}
              >
                {busy && <LoaderCircle className="animate-spin" />}
                {busy ? "Đang lưu…" : "Lưu môn học"}
              </Button>
            </DialogFooter>
          </div>
        )}
      </DialogContent>
    </Dialog>
  );
}
