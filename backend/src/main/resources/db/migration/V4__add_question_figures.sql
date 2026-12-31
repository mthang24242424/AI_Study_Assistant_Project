ALTER TABLE questions
    ADD COLUMN figure_json JSONB;

ALTER TABLE attempt_answers
    ADD COLUMN figure_snapshot JSONB;
