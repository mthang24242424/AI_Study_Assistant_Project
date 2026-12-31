ALTER TABLE study_documents DROP CONSTRAINT ck_study_documents_file_type;
ALTER TABLE study_documents
    ADD CONSTRAINT ck_study_documents_file_type CHECK (file_type IN ('PDF', 'TXT', 'PNG', 'JPG', 'WEBP'));

ALTER TABLE study_documents
    ADD COLUMN storage_provider VARCHAR(20) NOT NULL DEFAULT 'LOCAL',
    ADD COLUMN drive_file_id VARCHAR(255),
    ADD COLUMN drive_web_view_link VARCHAR(1000);

ALTER TABLE study_documents
    ADD CONSTRAINT ck_study_documents_storage_provider CHECK (storage_provider IN ('LOCAL', 'GOOGLE_DRIVE')),
    ADD CONSTRAINT ck_study_documents_drive_file_id CHECK (
        storage_provider <> 'GOOGLE_DRIVE' OR (drive_file_id IS NOT NULL AND btrim(drive_file_id) <> '')
    );

CREATE INDEX idx_study_documents_user_drive_file
    ON study_documents (user_id, drive_file_id)
    WHERE drive_file_id IS NOT NULL;

CREATE TABLE user_google_drive_tokens (
    user_id UUID PRIMARY KEY,
    google_email VARCHAR(255),
    access_token_enc TEXT NOT NULL,
    refresh_token_enc TEXT,
    token_expires_at TIMESTAMPTZ NOT NULL,
    scope VARCHAR(500) NOT NULL,
    app_folder_id VARCHAR(255),
    connected_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_user_google_drive_tokens_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT ck_user_google_drive_tokens_access_not_blank CHECK (btrim(access_token_enc) <> ''),
    CONSTRAINT ck_user_google_drive_tokens_scope_not_blank CHECK (btrim(scope) <> '')
);
