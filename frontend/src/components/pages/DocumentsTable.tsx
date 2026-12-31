import { ArrowLeftRight, Cloud, Eye, FileText, Image as ImageIcon, Sparkles, Trash2 } from "lucide-react";
import { Link } from "@tanstack/react-router";
import { Button } from "@/components/ui/button";
import type { DocumentWithSubject } from "@/components/pages/DocumentDialogs";
import { formatFileSize, isImageFileType } from "@/lib/document-helpers";

export function DocumentsTable({
  documents,
  onPreview,
  onDelete,
  onChangeSubject,
}: {
  documents: DocumentWithSubject[];
  onPreview: (doc: DocumentWithSubject) => void;
  onDelete: (doc: DocumentWithSubject) => void;
  onChangeSubject?: (doc: DocumentWithSubject) => void;
}) {
  return (
    <div className="overflow-x-auto">
      <table className="w-full min-w-[780px] text-left text-sm">
        <thead>
          <tr className="border-b text-xs text-muted-foreground">
            <th className="px-3 py-3 font-medium">Tài liệu</th>
            <th className="px-3 py-3 font-medium">Môn học</th>
            <th className="px-3 py-3 font-medium">Định dạng</th>
            <th className="px-3 py-3 font-medium">Dung lượng</th>
            <th className="px-3 py-3 font-medium">Ngày tải</th>
            <th className="px-3 py-3 text-right font-medium">Thao tác</th>
          </tr>
        </thead>
        <tbody className="divide-y divide-border">
          {documents.map((doc) => {
            const isImg = isImageFileType(doc.file_type);
            const isDrive = doc.storage_provider === "GOOGLE_DRIVE";
            return (
              <tr key={doc.id}>
                <td className="px-3 py-4">
                  <div className="flex items-center gap-3">
                    <span className="grid size-10 shrink-0 place-items-center rounded-xl bg-accent text-primary">
                      {isImg ? <ImageIcon className="size-4" /> : <FileText className="size-4" />}
                    </span>
                    <div className="min-w-0">
                      <p className="max-w-64 truncate font-medium text-ink" title={doc.file_name}>
                        {doc.title}
                      </p>
                      <p className="flex max-w-64 items-center gap-1.5 truncate text-xs text-muted-foreground">
                        <span className="truncate">{doc.file_name}</span>
                        {isDrive && (
                          <span className="inline-flex shrink-0 items-center gap-0.5 rounded bg-accent px-1.5 py-0.5 text-[10px] font-medium text-primary">
                            <Cloud className="size-2.5" /> Drive
                          </span>
                        )}
                      </p>
                    </div>
                  </div>
                </td>
                <td className="px-3 py-4">
                  <div className="flex items-center gap-1.5">
                    <Link
                      to="/subjects/$id"
                      params={{ id: doc.subject_id }}
                      className="text-xs font-medium text-primary hover:underline"
                    >
                      {doc.subject_name}
                    </Link>
                    {onChangeSubject && (
                      <button
                        type="button"
                        title="Đổi môn học"
                        aria-label={`Đổi môn học cho ${doc.title}`}
                        onClick={() => onChangeSubject(doc)}
                        className="rounded p-1 text-muted-foreground transition hover:bg-muted hover:text-primary"
                      >
                        <ArrowLeftRight className="size-3.5" />
                      </button>
                    )}
                  </div>
                </td>
                <td className="px-3 py-4">
                  <span className="rounded-full bg-muted px-2.5 py-1 text-xs font-medium">
                    {doc.file_type}
                  </span>
                </td>
                <td className="px-3 py-4 text-muted-foreground">{formatFileSize(doc.file_size)}</td>
                <td className="px-3 py-4 text-muted-foreground">
                  {new Date(doc.created_at).toLocaleDateString("vi-VN")}
                </td>
                <td className="px-3 py-4">
                  <div className="flex justify-end gap-1">
                    <Button asChild size="sm" variant="outline">
                      <Link
                        to="/quiz-generator"
                        search={{ subjectId: doc.subject_id, documentId: doc.id }}
                      >
                        <Sparkles /> Tạo đề AI
                      </Link>
                    </Button>
                    <Button
                      variant="ghost"
                      size="icon"
                      aria-label={`Xem nội dung ${doc.title}`}
                      title="Xem tài liệu"
                      onClick={() => onPreview(doc)}
                    >
                      <Eye />
                    </Button>
                    <Button
                      variant="ghost"
                      size="icon"
                      aria-label={`Xóa ${doc.title}`}
                      title="Xóa tài liệu"
                      onClick={() => onDelete(doc)}
                    >
                      <Trash2 className="text-destructive" />
                    </Button>
                  </div>
                </td>
              </tr>
            );
          })}
        </tbody>
      </table>
    </div>
  );
}
