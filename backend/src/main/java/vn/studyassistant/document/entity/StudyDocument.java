package vn.studyassistant.document.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

@Entity
@Table(name = "study_documents")
public class StudyDocument {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Column(name = "subject_id", nullable = false)
	private UUID subjectId;

	@Column(name = "user_id", nullable = false)
	private UUID userId;

	@Column(nullable = false, length = 200)
	private String title;

	@Column(name = "file_name", nullable = false, length = 255)
	private String fileName;

	@Column(name = "file_type", nullable = false, length = 20)
	private String fileType;

	/** Internal UUID filename for LOCAL storage, or "drive:<id>" for GOOGLE_DRIVE storage. */
	@Column(name = "file_path", nullable = false, length = 500)
	private String filePath;

	@Column(name = "file_size", nullable = false)
	private long fileSize;

	@Column(name = "extracted_content", nullable = false, columnDefinition = "text")
	private String extractedContent;

	@Column(name = "storage_provider", nullable = false, length = 20)
	private String storageProvider = "LOCAL";

	@Column(name = "drive_file_id", length = 255)
	private String driveFileId;

	@Column(name = "drive_web_view_link", length = 1000)
	private String driveWebViewLink;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected StudyDocument() {
	}

	public StudyDocument(
			UUID subjectId,
			UUID userId,
			String title,
			String fileName,
			String fileType,
			String filePath,
			long fileSize,
			String extractedContent) {
		this(subjectId, userId, title, fileName, fileType, filePath, fileSize, extractedContent, "LOCAL", null, null);
	}

	public StudyDocument(
			UUID subjectId,
			UUID userId,
			String title,
			String fileName,
			String fileType,
			String filePath,
			long fileSize,
			String extractedContent,
			String storageProvider,
			String driveFileId,
			String driveWebViewLink) {
		this.subjectId = subjectId;
		this.userId = userId;
		this.title = title;
		this.fileName = fileName;
		this.fileType = fileType;
		this.filePath = filePath;
		this.fileSize = fileSize;
		this.extractedContent = extractedContent;
		this.storageProvider = storageProvider == null || storageProvider.isBlank() ? "LOCAL" : storageProvider;
		this.driveFileId = driveFileId;
		this.driveWebViewLink = driveWebViewLink;
	}

	@PrePersist
	void setCreationTimestamps() {
		Instant now = Instant.now();
		createdAt = now;
		updatedAt = now;
	}

	@PreUpdate
	void setUpdatedTimestamp() {
		updatedAt = Instant.now();
	}

	public void refreshFromGoogleDrive(
			String title,
			String fileName,
			String fileType,
			String filePath,
			long fileSize,
			String extractedContent,
			String driveWebViewLink) {
		this.title = title;
		this.fileName = fileName;
		this.fileType = fileType;
		this.filePath = filePath;
		this.fileSize = fileSize;
		this.extractedContent = extractedContent;
		this.storageProvider = "GOOGLE_DRIVE";
		this.driveWebViewLink = driveWebViewLink;
	}

	public void moveToSubject(UUID subjectId) {
		this.subjectId = subjectId;
	}

	public UUID getId() { return id; }
	public UUID getSubjectId() { return subjectId; }
	public UUID getUserId() { return userId; }
	public String getTitle() { return title; }
	public String getFileName() { return fileName; }
	public String getFileType() { return fileType; }
	public String getFilePath() { return filePath; }
	public long getFileSize() { return fileSize; }
	public String getExtractedContent() { return extractedContent; }
	public String getStorageProvider() { return storageProvider; }
	public String getDriveFileId() { return driveFileId; }
	public String getDriveWebViewLink() { return driveWebViewLink; }
	public Instant getCreatedAt() { return createdAt; }
	public Instant getUpdatedAt() { return updatedAt; }
}
