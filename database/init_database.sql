-- ============================================================================
-- PROJECT: Hệ thống Học Ngoại ngữ Cá nhân hóa Tích hợp Trí tuệ Nhân tạo
-- DATABASE: PostgreSQL 16 (3NF + JSONB)
-- Single Source of Truth Schema (8 Core Tables & Enums)
-- ============================================================================

CREATE EXTENSION IF NOT EXISTS "pgcrypto";

-- ============================================================================
-- 1. ENUMS
-- ============================================================================
DO $$ BEGIN
    CREATE TYPE user_role AS ENUM ('LEARNER', 'LECTURER', 'ADMIN');
EXCEPTION
    WHEN duplicate_object THEN NULL;
END $$;

DO $$ BEGIN
    CREATE TYPE skill_type AS ENUM ('SPEAKING', 'LISTENING', 'READING', 'WRITING');
EXCEPTION
    WHEN duplicate_object THEN NULL;
END $$;

DO $$ BEGIN
    CREATE TYPE submission_status AS ENUM ('SUBMITTED', 'AI_PROCESSED', 'ADMIN_APPROVED');
EXCEPTION
    WHEN duplicate_object THEN NULL;
END $$;

-- ============================================================================
-- 2. CORE TABLES (8 Tables)
-- ============================================================================

-- 1. users
CREATE TABLE IF NOT EXISTS users (
    user_id        UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    username       VARCHAR(64) NOT NULL UNIQUE,
    email          VARCHAR(255) NOT NULL UNIQUE,
    password_hash  VARCHAR(255) NOT NULL,
    full_name      VARCHAR(255) NOT NULL,
    birth_date     DATE NULL,
    age            SMALLINT NULL CHECK (age BETWEEN 6 AND 120),
    gender         VARCHAR(20) NULL,
    occupation     VARCHAR(50) NULL,
    target_level   VARCHAR(100) NOT NULL DEFAULT 'B2',
    learning_goal  VARCHAR(255) NULL,
    role           user_role NOT NULL DEFAULT 'LEARNER',
    current_level  VARCHAR(50) NOT NULL DEFAULT 'A1',
    fcm_token      TEXT NULL,
    is_active      BOOLEAN NOT NULL DEFAULT TRUE,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_users_role ON users (role);
CREATE UNIQUE INDEX IF NOT EXISTS idx_users_username_lower ON users (LOWER(username));

-- 2. learning_items
CREATE TABLE IF NOT EXISTS learning_items (
    item_id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    content_text       TEXT NOT NULL,
    ipa_transcription  TEXT NOT NULL,
    sample_audio_url   TEXT NULL,
    difficulty_level   VARCHAR(50) NOT NULL DEFAULT 'A1',
    topic_tag          VARCHAR(100) NOT NULL DEFAULT 'general',
    created_at         TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_learning_items_topic_level
    ON learning_items (topic_tag, difficulty_level);

-- 3. user_memory_states (FSRS v6 DSR + 21 weights)
CREATE TABLE IF NOT EXISTS user_memory_states (
    state_id       UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id        UUID NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
    item_id        UUID NOT NULL REFERENCES learning_items(item_id) ON DELETE CASCADE,
    difficulty     DOUBLE PRECISION NOT NULL DEFAULT 5.0,
    stability      DOUBLE PRECISION NOT NULL DEFAULT 1.0,
    retrievability DOUBLE PRECISION NOT NULL DEFAULT 1.0,
    due_date       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    fsrs_weights   JSONB NOT NULL DEFAULT '[]'::jsonb,
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_user_memory_states_user_item UNIQUE (user_id, item_id)
);

CREATE INDEX IF NOT EXISTS idx_user_memory_states_due
    ON user_memory_states (user_id, due_date);

-- 4. review_logs
CREATE TABLE IF NOT EXISTS review_logs (
    log_id       UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    state_id     UUID NOT NULL REFERENCES user_memory_states(state_id) ON DELETE CASCADE,
    user_id      UUID NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
    rating       INTEGER NOT NULL CHECK (rating BETWEEN 1 AND 4),
    elapsed_days DOUBLE PRECISION NOT NULL DEFAULT 0.0,
    reviewed_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_review_logs_user_reviewed_at
    ON review_logs (user_id, reviewed_at DESC);

-- 5. assignments
CREATE TABLE IF NOT EXISTS assignments (
    assignment_id     UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    created_by        UUID NOT NULL REFERENCES users(user_id) ON DELETE RESTRICT,
    skill_type        skill_type NOT NULL,
    title             VARCHAR(255) NOT NULL,
    content_prompt    TEXT NOT NULL,
    media_url         TEXT NULL,
    reference_answers JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_assignments_skill_type
    ON assignments (skill_type, created_at DESC);

-- 6. submissions (Co-Grading AI + Lecturer/Admin)
CREATE TABLE IF NOT EXISTS submissions (
    submission_id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id               UUID NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
    assignment_id         UUID NOT NULL REFERENCES assignments(assignment_id) ON DELETE CASCADE,
    student_answer        TEXT NOT NULL,
    ai_score              DOUBLE PRECISION NULL,
    ai_feedback           JSONB NOT NULL DEFAULT '{}'::jsonb,
    lecturer_score        DOUBLE PRECISION NULL,
    lecturer_feedback     TEXT NULL,
    reviewed_by           UUID NULL REFERENCES users(user_id) ON DELETE SET NULL,
    final_score           DOUBLE PRECISION NULL,
    status                submission_status NOT NULL DEFAULT 'SUBMITTED',
    inter_rater_agreement DOUBLE PRECISION NULL,
    submitted_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    approved_at           TIMESTAMPTZ NULL
);

CREATE INDEX IF NOT EXISTS idx_submissions_user_status
    ON submissions (user_id, status, submitted_at DESC);
CREATE INDEX IF NOT EXISTS idx_submissions_status
    ON submissions (status, submitted_at DESC);

-- 7. speech_assessments
CREATE TABLE IF NOT EXISTS speech_assessments (
    assessment_id      UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    submission_id      UUID NULL UNIQUE REFERENCES submissions(submission_id) ON DELETE SET NULL,
    user_id            UUID NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
    item_id            UUID NULL REFERENCES learning_items(item_id) ON DELETE SET NULL,
    accuracy_score     DOUBLE PRECISION NOT NULL DEFAULT 0.0,
    fluency_score      DOUBLE PRECISION NOT NULL DEFAULT 0.0,
    completeness_score DOUBLE PRECISION NOT NULL DEFAULT 0.0,
    prosody_score      DOUBLE PRECISION NOT NULL DEFAULT 0.0,
    overall_score      DOUBLE PRECISION NOT NULL DEFAULT 0.0,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_speech_assessments_user
    ON speech_assessments (user_id, created_at DESC);

-- 8. phoneme_diagnostics
CREATE TABLE IF NOT EXISTS phoneme_diagnostics (
    diagnostic_id    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    assessment_id    UUID NOT NULL REFERENCES speech_assessments(assessment_id) ON DELETE CASCADE,
    word_text        VARCHAR(255) NOT NULL,
    expected_phoneme VARCHAR(64) NOT NULL,
    actual_phoneme   VARCHAR(64) NOT NULL,
    gop_score        DOUBLE PRECISION NOT NULL,
    start_ts         DOUBLE PRECISION NOT NULL,
    end_ts           DOUBLE PRECISION NOT NULL,
    is_error         BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE INDEX IF NOT EXISTS idx_phoneme_diagnostics_assessment
    ON phoneme_diagnostics (assessment_id);
