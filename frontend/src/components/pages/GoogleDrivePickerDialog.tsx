import { useCallback, useEffect, useRef, useState } from "react";
import { Check, Cloud, ExternalLink, FileText, Image as ImageIcon, LoaderCircle, Search, Unplug } from "lucide-react";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { extractApiError } from "@/lib/api-client";
import {
  formatFileSize,
  isImageFileType,
  MAX_UPLOAD_BATCH_FILES,
  stripDocumentExtension,
} from "@/lib/document-helpers";
import {
  disconnectGoogleDrive,
  fetchGoogleDriveAuthUrl,
  fetchGoogleDriveFiles,
  fetchGoogleDrivePickerToken,
  fetchGoogleDriveStatus,
  openGoogleDrivePicker,
} from "@/lib/google-drive-api";
import type { GoogleDriveFileItem, GoogleDriveImportItem, GoogleDriveStatus } from "@/types/document";

export function useGoogleDriveStatus() {
  const [status, setStatus] = useState<GoogleDriveStatus | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  const refresh = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      setStatus(await fetchGoogleDriveStatus());
    } catch (cause) {
      setError(extractApiError(cause).message);
      setStatus(null);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void refresh();
  }, [refresh]);

  const connect = useCallback(async (returnTo = "/documents") => {
    const authUrl = await fetchGoogleDriveAuthUrl(returnTo);
    window.location.assign(authUrl);
  }, []);

  const disconnect = useCallback(async () => {
    await disconnectGoogleDrive();
    await refresh();
  }, [refresh]);

  return { status, loading, error, refresh, connect, disconnect };
}

export function GoogleDriveConnectCard({
  status,
  loading,
  returnTo = "/settings",
  onRefresh,
}: {
  status: GoogleDriveStatus | null;
  loading: boolean;
  returnTo?: string;
  onRefresh: () => void;
}) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  async function handleConnect() {
    setError("");
    setBusy(true);
    try {
      const authUrl = await fetchGoogleDriveAuthUrl(returnTo);
      window.location.assign(authUrl);
    } catch (cause) {
      setError(extractApiError(cause).message);
      setBusy(false);
    }
  }

  async function handleDisconnect() {
    setError("");
    setBusy(true);
    try {
      await disconnectGoogleDrive();
      onRefresh();
    } catch (cause) {
      setError(extractApiError(cause).message);
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="space-y-3 rounded-2xl border bg-muted/20 p-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-3">
          <span className="grid size-10 shrink-0 place-items-center rounded-xl bg-accent text-primary">
            <Cloud className="size-5" />
          </span>
          <div>
            <p className="text-sm font-semibold text-ink">Google Drive</p>
            {loading ? (
              <p className="text-xs text-muted-foreground">Đang kiểm tra trạng thái…</p>
            ) : !status?.configured ? (
              <p className="text-xs text-muted-foreground">
                Máy chủ chưa cấu hình GOOGLE_DRIVE_CLIENT_ID / GOOGLE_DRIVE_CLIENT_SECRET.
              </p>
            ) : status.connected ? (
              <p className="text-xs text-success">
                Đã kết nối{status.google_email ? `: ${status.google_email}` : ""}
              </p>
            ) : (
              <p className="text-xs text-muted-foreground">
                Chưa kết nối. Cho phép tải tệp lớn lên Drive cá nhân và chọn tài liệu từ Drive.
              </p>
            )}
          </div>
        </div>
        {!loading && status?.configured && (
          status.connected ? (
            <Button type="button" variant="outline" size="sm" disabled={busy} onClick={() => void handleDisconnect()}>
              {busy ? <LoaderCircle className="animate-spin" /> : <Unplug />}
              Ngắt kết nối
            </Button>
          ) : (
            <Button type="button" size="sm" disabled={busy} onClick={() => void handleConnect()}>
              {busy ? <LoaderCircle className="animate-spin" /> : <Cloud />}
              Kết nối Google Drive
            </Button>
          )
        )}
      </div>
      {error && (
        <p role="alert" className="text-xs text-destructive">
          {error}
        </p>
      )}
    </div>
  );
}

export function GoogleDrivePickerDialog({
  open,
  onOpenChange,
  driveStatus,
  onConfirm,
  maxItems = MAX_UPLOAD_BATCH_FILES,
  busy = false,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  driveStatus: GoogleDriveStatus | null;
  onConfirm: (items: GoogleDriveImportItem[]) => void | Promise<void>;
  maxItems?: number;
  busy?: boolean;
}) {
  const [files, setFiles] = useState<GoogleDriveFileItem[]>([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const [search, setSearch] = useState("");
  const [selectedIds, setSelectedIds] = useState<string[]>([]);
  const [pickerLaunching, setPickerLaunching] = useState(false);
  const [importingPicked, setImportingPicked] = useState(false);
  const [fallbackToDialog, setFallbackToDialog] = useState(false);
  const directLaunchAttemptedRef = useRef(false);
  const onConfirmRef = useRef(onConfirm);
  const onOpenChangeRef = useRef(onOpenChange);

  useEffect(() => {
    onConfirmRef.current = onConfirm;
    onOpenChangeRef.current = onOpenChange;
  }, [onConfirm, onOpenChange]);

  const showFallbackDialog = open && (!driveStatus?.picker_enabled || fallbackToDialog);

  const loadFiles = useCallback(async (query?: string) => {
    setLoading(true);
    setError("");
    try {
      setFiles(await fetchGoogleDriveFiles(query?.trim() || undefined));
    } catch (cause) {
      setError(extractApiError(cause).message);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    if (!open) {
      directLaunchAttemptedRef.current = false;
      setFallbackToDialog(false);
      setImportingPicked(false);
      setPickerLaunching(false);
      setError("");
      setSelectedIds([]);
      return;
    }
    if (!driveStatus?.connected) return;
    if (driveStatus.picker_enabled && !fallbackToDialog) {
      if (directLaunchAttemptedRef.current) return;
      directLaunchAttemptedRef.current = true;
      let cancelled = false;

      async function launchDirectPicker() {
        setError("");
        setPickerLaunching(true);
        try {
          const tokenRes = await fetchGoogleDrivePickerToken();
          await new Promise((resolve) => setTimeout(resolve, 50));
          if (cancelled || !driveStatus) return;
          const picked = await openGoogleDrivePicker(driveStatus, tokenRes.access_token, maxItems);
          if (cancelled) return;
          if (picked && picked.length > 0) {
            setImportingPicked(true);
            try {
              await onConfirmRef.current(picked);
            } finally {
              setImportingPicked(false);
              if (!cancelled) {
                onOpenChangeRef.current(false);
              }
            }
          } else {
            onOpenChangeRef.current(false);
          }
        } catch (cause) {
          if (!cancelled) {
            setError(extractApiError(cause).message);
            setFallbackToDialog(true);
          }
        } finally {
          if (!cancelled) {
            setPickerLaunching(false);
          }
        }
      }

      void launchDirectPicker();
      return () => {
        cancelled = true;
      };
    }

    setSelectedIds([]);
    void loadFiles();
  }, [open, driveStatus, fallbackToDialog, maxItems, loadFiles]);

  function toggleFile(id: string) {
    setError("");
    setSelectedIds((current) => {
      if (current.includes(id)) {
        return current.filter((item) => item !== id);
      }
      if (current.length >= maxItems) {
        setError(`Chỉ có thể chọn tối đa ${maxItems} tệp mỗi lần.`);
        return current;
      }
      return [...current, id];
    });
  }

  async function handleLaunchOfficialPicker() {
    if (!driveStatus?.picker_enabled) return;
    setError("");
    setPickerLaunching(true);
    try {
      const tokenRes = await fetchGoogleDrivePickerToken();
      onOpenChange(false);
      await new Promise((resolve) => setTimeout(resolve, 50));
      const picked = await openGoogleDrivePicker(driveStatus, tokenRes.access_token, maxItems);
      if (picked && picked.length > 0) {
        await onConfirm(picked);
      }
    } catch (cause) {
      onOpenChange(true);
      setError(extractApiError(cause).message);
    } finally {
      setPickerLaunching(false);
    }
  }

  async function handleImportSelected() {
    if (selectedIds.length === 0) return;
    const items: GoogleDriveImportItem[] = selectedIds.map((id) => {
      const file = files.find((item) => item.id === id);
      return {
        drive_file_id: id,
        ...(file ? { title: stripDocumentExtension(file.name).slice(0, 200) } : {}),
      };
    });
    await onConfirm(items);
  }

  if (importingPicked) {
    return (
      <Dialog open>
        <DialogContent className="sm:max-w-sm">
          <DialogHeader>
            <DialogTitle className="flex items-center gap-2 text-base">
              <LoaderCircle className="size-4 animate-spin text-primary" />
              Đang nhập tài liệu từ Google Drive…
            </DialogTitle>
            <DialogDescription>
              Vui lòng chờ trong giây lát để hệ thống đọc và đồng bộ tệp đã chọn.
            </DialogDescription>
          </DialogHeader>
        </DialogContent>
      </Dialog>
    );
  }

  if (!showFallbackDialog) {
    return null;
  }

  return (
    <Dialog
      open={showFallbackDialog}
      onOpenChange={(next) => {
        if (!busy && !pickerLaunching) onOpenChange(next);
      }}
    >
      <DialogContent className="max-h-[88vh] overflow-y-auto sm:max-w-2xl">
        <DialogHeader>
          <DialogTitle className="flex items-center gap-2">
            <Cloud className="size-5 text-primary" />
            Chọn tài liệu từ Google Drive
          </DialogTitle>
          <DialogDescription>
            Chọn tối đa {maxItems} tệp PDF, TXT hoặc ảnh (PNG/JPG/WEBP), mỗi tệp tối đa 50 MB.
          </DialogDescription>
        </DialogHeader>

        <div className="space-y-4">
          <div className="flex flex-wrap items-center gap-2">
            <label className="flex min-w-0 flex-1 items-center gap-2 rounded-xl border bg-background px-3 py-2 text-sm">
              <Search className="size-4 shrink-0 text-muted-foreground" />
              <input
                value={search}
                onChange={(event) => setSearch(event.target.value)}
                onKeyDown={(event) => {
                  if (event.key === "Enter") {
                    event.preventDefault();
                    void loadFiles(search);
                  }
                }}
                placeholder="Tìm tên tệp trên Google Drive…"
                className="w-full bg-transparent text-sm text-ink outline-none"
              />
            </label>
            <Button type="button" variant="outline" size="sm" onClick={() => void loadFiles(search)} disabled={loading}>
              Tìm kiếm
            </Button>
            {driveStatus?.picker_enabled && (
              <Button
                type="button"
                variant="outline"
                size="sm"
                disabled={pickerLaunching || busy}
                onClick={() => void handleLaunchOfficialPicker()}
              >
                {pickerLaunching ? <LoaderCircle className="animate-spin" /> : <ExternalLink />}
                Mở Google Picker
              </Button>
            )}
          </div>

          {error && (
            <p role="alert" className="rounded-xl bg-destructive/10 p-3 text-sm text-destructive">
              {error}
            </p>
          )}

          {loading ? (
            <div className="flex items-center justify-center gap-2 py-10 text-sm text-muted-foreground">
              <LoaderCircle className="size-4 animate-spin" /> Đang tải tệp từ Google Drive…
            </div>
          ) : files.length === 0 ? (
            <div className="rounded-2xl border border-dashed p-8 text-center text-sm text-muted-foreground">
              Chưa tìm thấy tệp PDF, TXT hoặc ảnh nào có quyền truy cập trên Google Drive.
              {driveStatus?.picker_enabled && (
                <p className="mt-2">Hãy bấm <strong>Mở Google Picker</strong> để chọn tệp có sẵn từ Drive của bạn.</p>
              )}
            </div>
          ) : (
            <div className="max-h-80 space-y-1.5 overflow-y-auto pr-1">
              {files.map((file) => {
                const selected = selectedIds.includes(file.id);
                const isImg = isImageFileType(file.file_type);
                return (
                  <button
                    key={file.id}
                    type="button"
                    onClick={() => toggleFile(file.id)}
                    className={`flex w-full items-center gap-3 rounded-xl border p-3 text-left transition ${
                      selected
                        ? "border-primary bg-accent/50"
                        : "border-border bg-card hover:border-primary/40"
                    }`}
                  >
                    <span
                      className={`grid size-5 shrink-0 place-items-center rounded border ${
                        selected ? "border-primary bg-primary text-primary-foreground" : "border-input bg-background"
                      }`}
                    >
                      {selected && <Check className="size-3.5" />}
                    </span>
                    <span className="grid size-9 shrink-0 place-items-center rounded-lg bg-muted text-primary">
                      {isImg ? <ImageIcon className="size-4" /> : <FileText className="size-4" />}
                    </span>
                    <div className="min-w-0 flex-1">
                      <p className="truncate text-sm font-medium text-ink">{file.name}</p>
                      <p className="text-xs text-muted-foreground">
                        {file.file_type} · {file.size > 0 ? formatFileSize(file.size) : "Không rõ dung lượng"}
                      </p>
                    </div>
                  </button>
                );
              })}
            </div>
          )}
        </div>

        <DialogFooter className="flex-wrap items-center gap-2 sm:justify-between">
          <span className="text-xs text-muted-foreground">
            Đã chọn {selectedIds.length} / {maxItems} tệp
          </span>
          <div className="flex gap-2">
            <Button type="button" variant="outline" disabled={busy} onClick={() => onOpenChange(false)}>
              Đóng
            </Button>
            <Button type="button" disabled={busy || selectedIds.length === 0} onClick={() => void handleImportSelected()}>
              {busy ? <LoaderCircle className="animate-spin" /> : <Cloud />}
              {busy ? "Đang nhập…" : `Nhập ${selectedIds.length > 0 ? `${selectedIds.length} tệp` : "tài liệu"}`}
            </Button>
          </div>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
