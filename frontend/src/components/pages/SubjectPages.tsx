import { ArrowRight, BookOpen, FilePlus2, FileText, GraduationCap, Pencil, Plus, Search, Sparkles, Trash2 } from "lucide-react";
import { useCallback, useEffect, useState, type FormEvent } from "react";
import { Link } from "@tanstack/react-router";
import { documents, subjects } from "@/data/mockData";
import { PageLayout, PageTitle, SectionCard, StatCard } from "@/components/layout/PageLayout";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { AlertDialog, AlertDialogAction, AlertDialogCancel, AlertDialogContent, AlertDialogDescription, AlertDialogFooter, AlertDialogHeader, AlertDialogTitle } from "@/components/ui/alert-dialog";
import { createSubject, deleteSubject, fetchSubjects, updateSubject } from "@/lib/subject-api";
import { extractApiError } from "@/lib/api-client";
import type { Subject, SubjectPayload } from "@/types/subject";

const tones: Record<string, string> = { primary: "bg-accent text-primary", info: "bg-info-soft text-info", success: "bg-success-soft text-success", warning: "bg-warning-soft text-warning" };

export function SubjectsPage({ initialSearch = "" }: { initialSearch?: string | undefined } = {}) {
  const [items, setItems] = useState<Subject[]>([]);
  const [search, setSearch] = useState(initialSearch);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [dialogOpen, setDialogOpen] = useState(false);
  const [editing, setEditing] = useState<Subject | null>(null);
  const [deleting, setDeleting] = useState<Subject | null>(null);
  const [deleteError, setDeleteError] = useState("");
  const [deleteBusy, setDeleteBusy] = useState(false);

  const reload = useCallback(async (query = search) => {
    setError(""); setLoading(true);
    try { setItems(await fetchSubjects(query)); }
    catch (cause) { setError(extractApiError(cause).message); }
    finally { setLoading(false); }
  }, [search]);
  useEffect(() => {
    setSearch(initialSearch);
  }, [initialSearch]);
  useEffect(() => {
    const timer = window.setTimeout(() => { void reload(search); }, 250);
    return () => window.clearTimeout(timer);
  }, [search, reload]);

  async function save(payload: SubjectPayload) {
    if (editing) await updateSubject(editing.id, payload);
    else await createSubject(payload);
    setDialogOpen(false);
    await reload();
  }

  async function confirmDelete() {
    if (!deleting) return;
    setDeleteError(""); setDeleteBusy(true);
    try { await deleteSubject(deleting.id); setDeleting(null); await reload(); }
    catch (cause) { setDeleteError(extractApiError(cause).message); }
    finally { setDeleteBusy(false); }
  }

  const documentCount = items.reduce((sum, item) => sum + item.document_count, 0);
  const quizCount = items.reduce((sum, item) => sum + item.quiz_count, 0);
  return (
    <PageLayout title="Môn học" description="Quản lý môn học, tài liệu và bộ đề của bạn." action={<Button onClick={() => { setEditing(null); setDialogOpen(true); }}><Plus /> Thêm môn học</Button>}>
      <div className="grid gap-4 sm:grid-cols-3">
        <StatCard label="Môn học" value={`${items.length}`} note="Đang hoạt động" icon={BookOpen} />
        <StatCard label="Tài liệu" value={`${documentCount}`} note="Trong kết quả hiện tại" icon={FileText} tone="info" />
        <StatCard label="Bộ đề" value={`${quizCount}`} note="Chưa bị xóa mềm" icon={GraduationCap} tone="success" />
      </div>
      <SectionCard>
        <PageTitle detail={<label className="flex items-center gap-2 rounded-xl border px-3 py-2 text-sm"><Search className="size-4 text-muted-foreground" /><input aria-label="Tìm kiếm môn học" value={search} onChange={(event) => setSearch(event.target.value)} placeholder="Tìm theo tên môn học" className="w-44 bg-transparent outline-none sm:w-56" /></label>}>Danh sách môn học</PageTitle>
        {error && <p role="alert" className="mb-4 rounded-xl bg-destructive/10 p-3 text-sm text-destructive">{error}</p>}
        {loading ? <p className="py-10 text-center text-sm text-muted-foreground">Đang tải môn học…</p> : items.length === 0 ? <p className="py-10 text-center text-sm text-muted-foreground">{search ? "Không tìm thấy môn học phù hợp." : "Bạn chưa có môn học nào. Hãy tạo môn học đầu tiên."}</p> : <div className="grid gap-4 lg:grid-cols-2">
          {items.map((subject) => <article key={subject.id} className="rounded-2xl border border-border p-4 sm:p-5">
            <div className="flex items-start gap-4"><span className="grid size-12 shrink-0 place-items-center rounded-2xl bg-accent text-primary"><BookOpen className="size-5" /></span><div className="min-w-0 flex-1"><div className="flex items-start justify-between gap-3"><h3 className="font-semibold text-ink"><Link to="/subjects/$id" params={{ id: subject.id }} className="hover:text-primary">{subject.name}</Link></h3><div className="flex shrink-0 gap-1"><Button variant="ghost" size="icon" aria-label={`Sửa ${subject.name}`} onClick={() => { setEditing(subject); setDialogOpen(true); }}><Pencil /></Button><Button variant="ghost" size="icon" aria-label={`Xóa ${subject.name}`} onClick={() => { setDeleteError(""); setDeleting(subject); }}><Trash2 className="text-destructive" /></Button></div></div><p className="mt-2 min-h-5 text-sm text-muted-foreground">{subject.description || "Chưa có mô tả"}</p></div></div>
            <div className="mt-5 flex flex-wrap gap-5 border-t pt-4 text-xs text-muted-foreground"><span className="flex items-center gap-1.5"><FileText className="size-3.5" /> {subject.document_count} tài liệu</span><span className="flex items-center gap-1.5"><GraduationCap className="size-3.5" /> {subject.quiz_count} bộ đề</span><span className="ml-auto">Cập nhật {new Date(subject.updated_at).toLocaleDateString("vi-VN")}</span></div>
          </article>)}
        </div>}
      </SectionCard>
      <SubjectEditor open={dialogOpen} subject={editing} onOpenChange={setDialogOpen} onSave={save} />
      <AlertDialog open={Boolean(deleting)} onOpenChange={(open) => { if (!open && !deleteBusy) setDeleting(null); }}>
        <AlertDialogContent><AlertDialogHeader><AlertDialogTitle>Xóa môn học này?</AlertDialogTitle><AlertDialogDescription>Môn học và các bộ đề sẽ được ẩn. Lịch sử bài thi và snapshot câu trả lời được giữ nguyên.</AlertDialogDescription></AlertDialogHeader>
          {deleteError && <p role="alert" className="text-sm text-destructive">{deleteError}</p>}
          <AlertDialogFooter><AlertDialogCancel disabled={deleteBusy}>Hủy</AlertDialogCancel><AlertDialogAction disabled={deleteBusy} onClick={(event) => { event.preventDefault(); void confirmDelete(); }} className="bg-destructive text-destructive-foreground hover:bg-destructive/90">{deleteBusy ? "Đang xóa…" : "Xóa môn học"}</AlertDialogAction></AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </PageLayout>
  );
}

function SubjectEditor({ open, subject, onOpenChange, onSave }: { open: boolean; subject: Subject | null; onOpenChange: (open: boolean) => void; onSave: (payload: SubjectPayload) => Promise<void> }) {
  const [name, setName] = useState(subject?.name ?? "");
  const [description, setDescription] = useState(subject?.description ?? "");
  const [error, setError] = useState("");
  const [saving, setSaving] = useState(false);
  useEffect(() => { if (open) { setName(subject?.name ?? ""); setDescription(subject?.description ?? ""); setError(""); } }, [open, subject]);
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); setSaving(true); setError("");
    try { await onSave({ name: name.trim(), description: description.trim() || null }); }
    catch (cause) { setError(extractApiError(cause).message); }
    finally { setSaving(false); }
  }
  return <Dialog open={open} onOpenChange={(next) => { if (!saving) onOpenChange(next); }}>
    <DialogContent><DialogHeader><DialogTitle>{subject ? "Sửa môn học" : "Tạo môn học"}</DialogTitle><DialogDescription>Nhập tên và mô tả cho môn học. Tên tối đa 100 ký tự, mô tả tối đa 500 ký tự.</DialogDescription></DialogHeader>
      <form onSubmit={submit} className="space-y-4"><label className="block text-sm font-medium">Tên môn học<input required maxLength={100} value={name} onChange={(event) => setName(event.target.value)} className="mt-2 w-full rounded-md border bg-background px-3 py-2 text-sm" /></label><label className="block text-sm font-medium">Mô tả<textarea maxLength={500} value={description} onChange={(event) => setDescription(event.target.value)} rows={4} className="mt-2 w-full resize-y rounded-md border bg-background px-3 py-2 text-sm" /></label>
        {error && <p role="alert" className="text-sm text-destructive">{error}</p>}
        <DialogFooter><Button type="button" variant="outline" disabled={saving} onClick={() => onOpenChange(false)}>Hủy</Button><Button type="submit" disabled={saving}>{saving ? "Đang lưu…" : "Lưu"}</Button></DialogFooter>
      </form>
    </DialogContent>
  </Dialog>;
}

export function SubjectDetailPage() {
  const subject = subjects[0];
  const items = documents.filter((item) => item.subject === subject.name);
  const Icon = subject.icon;
  return (
    <PageLayout title={subject.name} description={`${subject.code} · ${subject.description}`} action={<Link to="/quiz-generator" className="inline-flex items-center gap-2 rounded-xl bg-primary px-4 py-2.5 text-sm font-semibold text-primary-foreground"><Sparkles className="size-4" /> Create with AI</Link>}>
      <div className="grid gap-4 sm:grid-cols-3"><StatCard label="Study materials" value={`${subject.documents}`} note="Files in this subject" icon={FileText} tone="info" /><StatCard label="Quiz sets" value={`${subject.quizzes}`} note="Practice and review" icon={GraduationCap} tone="success" /><StatCard label="Your progress" value={`${subject.progress}%`} note="Based on completed practice" icon={Icon} /></div>
      <SectionCard>
        <PageTitle detail={<div className="flex gap-2"><button type="button" className="inline-flex items-center gap-2 rounded-xl border px-3 py-2 text-sm text-ink"><FilePlus2 className="size-4" /> Add material</button><Link to="/documents" className="rounded-xl bg-accent px-3 py-2 text-sm font-medium text-primary">View all</Link></div>}>Recent materials</PageTitle>
        <div className="divide-y divide-border">{items.length ? items.map((doc) => <div key={doc.id} className="flex flex-wrap items-center gap-3 py-4"><span className={`grid size-10 place-items-center rounded-xl ${tones[doc.color]}`}><FileText className="size-5" /></span><div className="min-w-0 flex-1"><p className="truncate text-sm font-medium text-ink">{doc.name}</p><p className="mt-1 text-xs text-muted-foreground">{doc.type} · {doc.size} · Added {doc.added}</p></div><button type="button" className="rounded-xl border px-3 py-2 text-xs font-medium text-ink">Preview</button></div>) : <p className="py-8 text-sm text-muted-foreground">No study materials yet.</p>}</div>
      </SectionCard>
      <SectionCard>
        <PageTitle detail={<Link to="/quizzes" className="text-xs font-medium text-primary">View all quiz sets <ArrowRight className="ml-1 inline size-3.5" /></Link>}>Recent quiz sets</PageTitle>
        <div className="grid gap-3 sm:grid-cols-2">{["Core concepts review", "Chapter 1 practice", "Key terms check"].slice(0, Math.min(3, subject.quizzes)).map((title, index) => <Link key={title} to="/quizzes" className="flex items-center gap-3 rounded-2xl border p-4 hover:border-primary/40"><span className={`grid size-10 place-items-center rounded-xl ${tones[subject.color]}`}><GraduationCap className="size-5" /></span><div className="min-w-0 flex-1"><p className="truncate text-sm font-medium text-ink">{title}</p><p className="mt-1 text-xs text-muted-foreground">{index === 0 ? 15 : 10} questions · {index === 0 ? "Medium" : "Easy"}</p></div><ArrowRight className="size-4 text-muted-foreground" /></Link>)}</div>
      </SectionCard>
    </PageLayout>
  );
}



