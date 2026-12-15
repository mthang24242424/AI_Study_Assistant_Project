import { CalendarDays, FileText, FolderOpen, MoreHorizontal, Search, SlidersHorizontal, Upload } from "lucide-react";
import { Link } from "@tanstack/react-router";
import { documents } from "@/data/mockData";
import { PageLayout, SectionCard, StatCard } from "@/components/layout/PageLayout";

const tones: Record<string, string> = { primary: "bg-accent text-primary", info: "bg-info-soft text-info", success: "bg-success-soft text-success", warning: "bg-warning-soft text-warning" };

export function DocumentsPage() {
  return (
    <PageLayout title="Study Materials" description="Your library of PDFs and notes, ready to support your next practice session." action={<button type="button" className="inline-flex items-center gap-2 rounded-xl bg-primary px-4 py-2.5 text-sm font-semibold text-primary-foreground"><Upload className="size-4" /> Upload material</button>}>
      <div className="grid gap-4 sm:grid-cols-3"><StatCard label="All materials" value="32" note="Across 4 subjects" icon={FolderOpen} /><StatCard label="PDF files" value="24" note="Study guides and notes" icon={FileText} tone="info" /><StatCard label="Added this month" value="6" note="Keep your library fresh" icon={CalendarDays} tone="success" /></div>
      <SectionCard>
        <div className="mb-5 flex flex-wrap items-center justify-between gap-3"><div className="flex min-w-0 flex-1 items-center gap-2 rounded-xl border px-3 py-2.5 text-sm text-muted-foreground sm:max-w-sm"><Search className="size-4" /><span>Search files and subjects</span></div><div className="flex gap-2"><button type="button" className="inline-flex items-center gap-2 rounded-xl border px-3 py-2.5 text-sm text-ink"><SlidersHorizontal className="size-4" /> All subjects</button><button type="button" className="grid size-10 place-items-center rounded-xl border text-ink" aria-label="More filters"><MoreHorizontal className="size-4" /></button></div></div>
        <div className="hidden grid-cols-[minmax(0,1.6fr)_minmax(130px,1fr)_100px_120px_40px] gap-3 border-b px-3 pb-3 text-xs font-medium uppercase tracking-wide text-muted-foreground md:grid"><span>File</span><span>Subject</span><span>Type</span><span>Added</span><span /></div>
        <div className="divide-y divide-border">{documents.map((doc) => <div key={doc.id} className="grid gap-3 py-4 md:grid-cols-[minmax(0,1.6fr)_minmax(130px,1fr)_100px_120px_40px] md:items-center md:px-3"><div className="flex min-w-0 items-center gap-3"><span className={`grid size-11 shrink-0 place-items-center rounded-xl ${tones[doc.color]}`}><FileText className="size-5" /></span><div className="min-w-0"><p className="truncate text-sm font-medium text-ink">{doc.name}</p><p className="mt-1 text-xs text-muted-foreground">{doc.size} · {doc.pages} {doc.type === "PDF" ? "pages" : "text file"}</p></div></div><Link to="/subject-details" className="text-xs text-primary hover:underline">{doc.subject}</Link><span className="text-xs text-muted-foreground">{doc.type}</span><span className="text-xs text-muted-foreground">{doc.added}</span><button type="button" aria-label={`More options for ${doc.name}`} className="hidden rounded-lg p-2 text-muted-foreground hover:bg-muted md:block"><MoreHorizontal className="size-4" /></button></div>)}</div>
      </SectionCard>
    </PageLayout>
  );
}


