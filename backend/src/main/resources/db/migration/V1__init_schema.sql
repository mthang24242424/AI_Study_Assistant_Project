CREATE TABLE users (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    email VARCHAR(255) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    full_name VARCHAR(100) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_users_email UNIQUE (email),
    CONSTRAINT ck_users_email_not_blank CHECK (btrim(email) <> ''),
    CONSTRAINT ck_users_password_hash_not_blank CHECK (btrim(password_hash) <> ''),
    CONSTRAINT ck_users_full_name_not_blank CHECK (btrim(full_name) <> '')
);

CREATE TABLE subjects (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    name VARCHAR(100) NOT NULL,
    description VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_at TIMESTAMPTZ,
    CONSTRAINT fk_subjects_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT ck_subjects_name_not_blank CHECK (btrim(name) <> '')
);

CREATE TABLE study_documents (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    subject_id UUID NOT NULL,
    user_id UUID NOT NULL,
    title VARCHAR(200) NOT NULL,
    file_name VARCHAR(255) NOT NULL,
    file_type VARCHAR(20) NOT NULL,
    file_path VARCHAR(500) NOT NULL,
    file_size BIGINT NOT NULL,
    extracted_content TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_study_documents_subject FOREIGN KEY (subject_id) REFERENCES subjects (id) ON DELETE CASCADE,
    CONSTRAINT fk_study_documents_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT ck_study_documents_title_not_blank CHECK (btrim(title) <> ''),
    CONSTRAINT ck_study_documents_file_name_not_blank CHECK (btrim(file_name) <> ''),
    CONSTRAINT ck_study_documents_file_type CHECK (file_type IN ('PDF', 'TXT')),
    CONSTRAINT ck_study_documents_file_path_not_blank CHECK (btrim(file_path) <> ''),
    CONSTRAINT ck_study_documents_file_size CHECK (file_size > 0)
);

CREATE TABLE quizzes (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    subject_id UUID NOT NULL,
    title VARCHAR(200) NOT NULL,
    difficulty VARCHAR(20) NOT NULL,
    question_count INTEGER NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_at TIMESTAMPTZ,
    CONSTRAINT fk_quizzes_subject FOREIGN KEY (subject_id) REFERENCES subjects (id) ON DELETE CASCADE,
    CONSTRAINT ck_quizzes_title_not_blank CHECK (btrim(title) <> ''),
    CONSTRAINT ck_quizzes_difficulty CHECK (difficulty IN ('EASY', 'MEDIUM', 'HARD')),
    CONSTRAINT ck_quizzes_question_count CHECK (question_count > 0)
);

CREATE TABLE questions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    quiz_id UUID NOT NULL,
    content TEXT NOT NULL,
    options JSONB NOT NULL,
    correct_answer CHAR(1) NOT NULL,
    explanation TEXT NOT NULL,
    source_reference TEXT,
    order_index INTEGER NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_questions_quiz FOREIGN KEY (quiz_id) REFERENCES quizzes (id) ON DELETE CASCADE,
    CONSTRAINT ck_questions_content_not_blank CHECK (btrim(content) <> ''),
    CONSTRAINT ck_questions_options_object CHECK (
        jsonb_typeof(options) = 'object'
        AND options ?& ARRAY['A', 'B', 'C', 'D']
    ),
    CONSTRAINT ck_questions_correct_answer CHECK (correct_answer IN ('A', 'B', 'C', 'D')),
    CONSTRAINT ck_questions_correct_answer_in_options CHECK (options ? correct_answer::text),
    CONSTRAINT ck_questions_explanation_not_blank CHECK (btrim(explanation) <> ''),
    CONSTRAINT ck_questions_order_index CHECK (order_index > 0),
    CONSTRAINT uq_questions_quiz_order UNIQUE (quiz_id, order_index)
);

CREATE TABLE attempts (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    quiz_id UUID NOT NULL,
    source_attempt_id UUID,
    user_id UUID NOT NULL,
    status VARCHAR(20) NOT NULL,
    attempt_type VARCHAR(30) NOT NULL,
    started_at TIMESTAMPTZ NOT NULL,
    deadline_at TIMESTAMPTZ NOT NULL,
    completed_at TIMESTAMPTZ,
    score DECIMAL(4, 2),
    correct_count INTEGER,
    total_questions INTEGER NOT NULL,
    duration_seconds INTEGER,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_attempts_quiz FOREIGN KEY (quiz_id) REFERENCES quizzes (id) ON DELETE RESTRICT,
    CONSTRAINT fk_attempts_source_attempt FOREIGN KEY (source_attempt_id) REFERENCES attempts (id) ON DELETE SET NULL,
    CONSTRAINT fk_attempts_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT ck_attempts_status CHECK (status IN ('IN_PROGRESS', 'COMPLETED', 'TIMEOUT')),
    CONSTRAINT ck_attempts_attempt_type CHECK (attempt_type IN ('NORMAL', 'WRONG_ANSWER_REVIEW')),
    CONSTRAINT ck_attempts_deadline CHECK (deadline_at >= started_at),
    CONSTRAINT ck_attempts_completed_at CHECK (completed_at IS NULL OR completed_at >= started_at),
    CONSTRAINT ck_attempts_score CHECK (score IS NULL OR score BETWEEN 0 AND 10),
    CONSTRAINT ck_attempts_correct_count CHECK (
        correct_count IS NULL OR correct_count BETWEEN 0 AND total_questions
    ),
    CONSTRAINT ck_attempts_total_questions CHECK (total_questions > 0),
    CONSTRAINT ck_attempts_duration CHECK (duration_seconds IS NULL OR duration_seconds >= 0)
);

CREATE TABLE ai_generation_previews (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    subject_id UUID NOT NULL,
    document_id UUID,
    validated_payload JSONB NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    used_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_ai_generation_previews_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_ai_generation_previews_subject FOREIGN KEY (subject_id) REFERENCES subjects (id) ON DELETE CASCADE,
    CONSTRAINT fk_ai_generation_previews_document FOREIGN KEY (document_id) REFERENCES study_documents (id) ON DELETE SET NULL,
    CONSTRAINT ck_ai_generation_previews_payload_object CHECK (jsonb_typeof(validated_payload) = 'object'),
    CONSTRAINT ck_ai_generation_previews_expiration CHECK (expires_at > created_at),
    CONSTRAINT ck_ai_generation_previews_used_at CHECK (used_at IS NULL OR used_at >= created_at)
);

CREATE TABLE attempt_answers (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    attempt_id UUID NOT NULL,
    question_id UUID,
    question_snapshot TEXT NOT NULL,
    options_snapshot JSONB NOT NULL,
    correct_answer_snapshot CHAR(1) NOT NULL,
    explanation_snapshot TEXT NOT NULL,
    selected_option CHAR(1),
    is_correct BOOLEAN,
    order_index INTEGER NOT NULL,
    CONSTRAINT fk_attempt_answers_attempt FOREIGN KEY (attempt_id) REFERENCES attempts (id) ON DELETE CASCADE,
    CONSTRAINT fk_attempt_answers_question FOREIGN KEY (question_id) REFERENCES questions (id) ON DELETE SET NULL,
    CONSTRAINT ck_attempt_answers_question_snapshot_not_blank CHECK (btrim(question_snapshot) <> ''),
    CONSTRAINT ck_attempt_answers_options_snapshot_object CHECK (jsonb_typeof(options_snapshot) = 'object'),
    CONSTRAINT ck_attempt_answers_correct_answer CHECK (correct_answer_snapshot IN ('A', 'B', 'C', 'D')),
    CONSTRAINT ck_attempt_answers_selected_option CHECK (
        selected_option IS NULL OR selected_option IN ('A', 'B', 'C', 'D')
    ),
    CONSTRAINT ck_attempt_answers_explanation_snapshot_not_blank CHECK (btrim(explanation_snapshot) <> ''),
    CONSTRAINT ck_attempt_answers_order_index CHECK (order_index > 0),
    CONSTRAINT uq_attempt_answers_attempt_order UNIQUE (attempt_id, order_index)
);

CREATE UNIQUE INDEX uq_attempt_answers_attempt_question
    ON attempt_answers (attempt_id, question_id)
    WHERE question_id IS NOT NULL;

CREATE INDEX idx_subjects_user_id ON subjects (user_id);
CREATE INDEX idx_study_documents_subject_id ON study_documents (subject_id);
CREATE INDEX idx_study_documents_user_id ON study_documents (user_id);
CREATE INDEX idx_quizzes_subject_id ON quizzes (subject_id);
CREATE INDEX idx_questions_quiz_id ON questions (quiz_id);
CREATE INDEX idx_attempts_user_id ON attempts (user_id);
CREATE INDEX idx_attempts_quiz_id ON attempts (quiz_id);
CREATE INDEX idx_attempts_source_attempt_id ON attempts (source_attempt_id);
CREATE INDEX idx_ai_generation_previews_user_id ON ai_generation_previews (user_id);
CREATE INDEX idx_ai_generation_previews_subject_id ON ai_generation_previews (subject_id);
CREATE INDEX idx_ai_generation_previews_document_id ON ai_generation_previews (document_id);
CREATE INDEX idx_ai_generation_previews_expires_at ON ai_generation_previews (expires_at);
CREATE INDEX idx_attempt_answers_question_id ON attempt_answers (question_id);
