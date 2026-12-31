// @vitest-environment jsdom
import "@testing-library/jest-dom/vitest";
import { cleanup, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { GoogleDrivePickerDialog } from "@/components/pages/GoogleDrivePickerDialog";
import type { GoogleDriveStatus } from "@/types/document";

const fetchGoogleDrivePickerToken = vi.fn();
const openGoogleDrivePicker = vi.fn();
const fetchGoogleDriveFiles = vi.fn();

vi.mock("@/lib/google-drive-api", () => ({
  disconnectGoogleDrive: vi.fn(),
  fetchGoogleDriveAuthUrl: vi.fn(),
  fetchGoogleDriveFiles: (...args: unknown[]) => fetchGoogleDriveFiles(...args),
  fetchGoogleDrivePickerToken: (...args: unknown[]) => fetchGoogleDrivePickerToken(...args),
  fetchGoogleDriveStatus: vi.fn(),
  openGoogleDrivePicker: (...args: unknown[]) => openGoogleDrivePicker(...args),
}));

const baseStatus: GoogleDriveStatus = {
  configured: true,
  connected: true,
  google_email: "student@example.com",
  picker_enabled: true,
  api_key: "test-key",
  app_id: "123456",
};

describe("GoogleDrivePickerDialog", () => {
  afterEach(() => {
    cleanup();
    vi.clearAllMocks();
  });

  it("launches official Google Picker directly without showing the intermediate modal when picker is enabled", async () => {
    const picked = [{ drive_file_id: "drive-1", title: "BTVN_SS6" }];
    fetchGoogleDrivePickerToken.mockResolvedValue({ access_token: "tok-123" });
    openGoogleDrivePicker.mockResolvedValue(picked);
    const onConfirm = vi.fn().mockResolvedValue(undefined);
    const onOpenChange = vi.fn();

    render(
      <GoogleDrivePickerDialog
        open
        onOpenChange={onOpenChange}
        driveStatus={baseStatus}
        onConfirm={onConfirm}
      />,
    );

    expect(screen.queryByText("Chọn tài liệu từ Google Drive")).not.toBeInTheDocument();

    await waitFor(() => expect(fetchGoogleDrivePickerToken).toHaveBeenCalledTimes(1));
    await waitFor(() => expect(openGoogleDrivePicker).toHaveBeenCalledWith(baseStatus, "tok-123", 20));
    await waitFor(() => expect(onConfirm).toHaveBeenCalledWith(picked));
    await waitFor(() => expect(onOpenChange).toHaveBeenCalledWith(false));
    expect(fetchGoogleDriveFiles).not.toHaveBeenCalled();
  });

  it("shows the fallback dialog and loads Drive files when picker is disabled", async () => {
    fetchGoogleDriveFiles.mockResolvedValue([
      {
        id: "drive-2",
        name: "Notes.pdf",
        mime_type: "application/pdf",
        file_type: "PDF",
        size: 2048,
      },
    ]);

    render(
      <GoogleDrivePickerDialog
        open
        onOpenChange={vi.fn()}
        driveStatus={{ ...baseStatus, picker_enabled: false }}
        onConfirm={vi.fn()}
      />,
    );

    expect(await screen.findByText("Chọn tài liệu từ Google Drive")).toBeInTheDocument();
    expect(await screen.findByText("Notes.pdf")).toBeInTheDocument();
    expect(fetchGoogleDrivePickerToken).not.toHaveBeenCalled();
    expect(openGoogleDrivePicker).not.toHaveBeenCalled();
  });
});
