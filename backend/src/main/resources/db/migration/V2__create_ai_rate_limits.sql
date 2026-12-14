CREATE TABLE ai_rate_limits (
    user_id UUID PRIMARY KEY,
    window_date DATE NOT NULL,
    request_count INTEGER NOT NULL DEFAULT 0,
    last_request_at TIMESTAMPTZ,
    CONSTRAINT fk_ai_rate_limits_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT ck_ai_rate_limits_request_count CHECK (request_count BETWEEN 0 AND 15)
);
