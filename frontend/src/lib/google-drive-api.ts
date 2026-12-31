import { apiClient } from "@/lib/api-client";
import type {
  GoogleDriveFileItem,
  GoogleDriveImportItem,
  GoogleDriveStatus,
} from "@/types/document";

export async function fetchGoogleDriveStatus(): Promise<GoogleDriveStatus> {
  const response = await apiClient.get<GoogleDriveStatus>("/integrations/google-drive/status");
  return response.data;
}

export async function fetchGoogleDriveAuthUrl(returnTo = "/documents"): Promise<string> {
  const response = await apiClient.get<{ auth_url: string }>(
    "/integrations/google-drive/auth-url",
    { params: { returnTo } },
  );
  return response.data.auth_url;
}

export async function disconnectGoogleDrive(): Promise<void> {
  await apiClient.post("/integrations/google-drive/disconnect");
}

export async function fetchGoogleDrivePickerToken(): Promise<{
  access_token: string;
  expires_at: string;
}> {
  const response = await apiClient.get<{ access_token: string; expires_at: string }>(
    "/integrations/google-drive/picker-token",
  );
  return response.data;
}

export async function fetchGoogleDriveFiles(query?: string): Promise<GoogleDriveFileItem[]> {
  const response = await apiClient.get<GoogleDriveFileItem[]>("/integrations/google-drive/files", {
    params: query ? { q: query } : undefined,
  });
  return response.data;
}

const PICKER_SCRIPT_URL = "https://apis.google.com/js/api.js";
const SUPPORTED_PICKER_MIMES = [
  "application/pdf",
  "text/plain",
  "image/png",
  "image/jpeg",
  "image/jpg",
  "image/webp",
  "application/vnd.google-apps.document",
  "application/vnd.google-apps.presentation",
].join(",");

interface GooglePickerDoc {
  id: string;
  name: string;
}

interface GooglePickerData {
  action: string;
  docs?: GooglePickerDoc[];
}

interface GapiLike {
  load: (api: string, callback: () => void) => void;
}

interface GooglePickerApi {
  picker: {
    DocsView: new (viewId?: unknown) => {
      setIncludeFolders: (value: boolean) => unknown;
      setMimeTypes: (mimes: string) => unknown;
      setParent: (parentId: string) => unknown;
      setOwnedByMe: (ownedByMe: boolean) => unknown;
      setLabel: (label: string) => unknown;
    };
    ViewId: { DOCS: unknown };
    Feature: { MULTISELECT_ENABLED: unknown; SUPPORT_DRIVES?: unknown };
    Action: { PICKED: string; CANCEL: string };
    PickerBuilder: new () => {
      addView: (view: unknown) => unknown;
      enableFeature: (feature: unknown) => unknown;
      setOAuthToken: (token: string) => unknown;
      setDeveloperKey: (key: string) => unknown;
      setAppId: (id: string) => unknown;
      setMaxItems: (max: number) => unknown;
      setCallback: (cb: (data: GooglePickerData) => void) => unknown;
      build: () => { setVisible: (visible: boolean) => void };
    };
  };
}

declare global {
  interface Window {
    gapi?: GapiLike;
    google?: GooglePickerApi;
  }
}

let pickerLoadPromise: Promise<void> | null = null;

function loadGooglePickerScript(): Promise<void> {
  if (typeof window === "undefined") {
    return Promise.reject(new Error("Google Picker chỉ hoạt động trên trình duyệt."));
  }
  if (window.google?.picker) {
    return Promise.resolve();
  }
  if (pickerLoadPromise) {
    return pickerLoadPromise;
  }
  pickerLoadPromise = new Promise<void>((resolve, reject) => {
    const script = document.createElement("script");
    script.src = PICKER_SCRIPT_URL;
    script.async = true;
    script.addEventListener("load", () => {
      const gapi = window.gapi;
      if (!gapi) {
        reject(new Error("Không thể khởi tạo Google Picker SDK."));
        return;
      }
      gapi.load("picker", () => resolve());
    });
    script.addEventListener("error", () => {
      pickerLoadPromise = null;
      reject(new Error("Không thể tải Google Picker SDK."));
    });
    document.head.appendChild(script);
  });
  return pickerLoadPromise;
}

export async function openGoogleDrivePicker(
  status: GoogleDriveStatus,
  accessToken: string,
  maxItems = 20,
): Promise<GoogleDriveImportItem[] | null> {
  if (!status.picker_enabled || !status.api_key) {
    return null;
  }
  await loadGooglePickerScript();
  const google = window.google;
  if (!google?.picker) {
    return null;
  }

  return new Promise<GoogleDriveImportItem[] | null>((resolve) => {
    const myDriveView = new google.picker.DocsView(google.picker.ViewId.DOCS);
    myDriveView.setIncludeFolders(true);
    myDriveView.setParent("root");
    myDriveView.setMimeTypes(SUPPORTED_PICKER_MIMES);
    myDriveView.setLabel("Drive của tôi");

    const sharedView = new google.picker.DocsView(google.picker.ViewId.DOCS);
    sharedView.setIncludeFolders(true);
    sharedView.setOwnedByMe(false);
    sharedView.setMimeTypes(SUPPORTED_PICKER_MIMES);
    sharedView.setLabel("Được chia sẻ");

    const allDocsView = new google.picker.DocsView(google.picker.ViewId.DOCS);
    allDocsView.setIncludeFolders(true);
    allDocsView.setMimeTypes(SUPPORTED_PICKER_MIMES);
    allDocsView.setLabel("Tất cả tệp hỗ trợ");

    const builder = new google.picker.PickerBuilder();
    builder.addView(myDriveView);
    builder.addView(sharedView);
    builder.addView(allDocsView);
    builder.enableFeature(google.picker.Feature.MULTISELECT_ENABLED);
    if (google.picker.Feature.SUPPORT_DRIVES) {
      builder.enableFeature(google.picker.Feature.SUPPORT_DRIVES);
    }
    builder.setOAuthToken(accessToken);
    builder.setDeveloperKey(status.api_key!);
    if (status.app_id) {
      builder.setAppId(status.app_id);
    }
    builder.setMaxItems(maxItems);
    builder.setCallback((data: GooglePickerData) => {
      if (data.action === google.picker.Action.PICKED && data.docs) {
        resolve(
          data.docs.map((doc) => ({
            drive_file_id: doc.id,
            title: doc.name.replace(/\.(pdf|txt|png|jpg|jpeg|webp)$/i, "").slice(0, 200),
          })),
        );
      } else if (data.action === google.picker.Action.CANCEL) {
        resolve([]);
      }
    });
    const picker = builder.build();
    picker.setVisible(true);
  });
}
