package vn.studyassistant.googledrive.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonProperty;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

public record GoogleDriveImportRequest(
		@NotEmpty @Size(max = 20) @Valid List<ImportItem> items) {

	public record ImportItem(
			@NotBlank @JsonProperty("drive_file_id") String driveFileId,
			String title) {
	}
}
