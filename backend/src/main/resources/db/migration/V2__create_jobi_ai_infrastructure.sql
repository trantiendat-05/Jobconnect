-- REVIEW REQUIRED: do not execute on Supabase before explicit approval.
-- V1 and all 15 business tables remain unchanged. UUIDs are supplied by Java.
-- 768 is the reviewed output-dimension contract; a live Gemini check must confirm it.
-- Flyway must execute this PostgreSQL migration transactionally (default behavior).

DO $bootstrap$
DECLARE
    vector_schema TEXT;
    vector_version TEXT;
BEGIN
    SELECT n.nspname, e.extversion INTO vector_schema, vector_version
    FROM pg_catalog.pg_extension e
    JOIN pg_catalog.pg_namespace n ON n.oid = e.extnamespace
    WHERE e.extname = 'vector';

    IF vector_schema IS NULL THEN
        CREATE SCHEMA IF NOT EXISTS extensions;
        CREATE EXTENSION vector WITH SCHEMA extensions;
        SELECT n.nspname, e.extversion INTO vector_schema, vector_version
        FROM pg_catalog.pg_extension e
        JOIN pg_catalog.pg_namespace n ON n.oid = e.extnamespace
        WHERE e.extname = 'vector';
    END IF;

    IF split_part(vector_version, '.', 1)::INTEGER = 0
       AND split_part(vector_version, '.', 2)::INTEGER < 7 THEN
        RAISE EXCEPTION 'Jobi requires pgvector >= 0.7; review an extension upgrade separately';
    END IF;
    -- Resolve vector types/operators from the actual extension schema, without moving it.
    -- Transaction-scoped only: no persistent database/role search_path change.
    PERFORM pg_catalog.set_config('search_path', 'pg_catalog,' || pg_catalog.quote_ident(vector_schema), TRUE);
END;
$bootstrap$;

-- Deliberately fail if an unrelated schema already exists; never overwrite it.
CREATE SCHEMA jobi_ai;
REVOKE ALL ON SCHEMA jobi_ai FROM PUBLIC;

CREATE TABLE jobi_ai.ai_conversations (
    id UUID NOT NULL,
    candidate_id UUID NOT NULL,
    title VARCHAR(150) NOT NULL,
    next_turn_no BIGINT NOT NULL DEFAULT 1,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT pk_ai_conversations PRIMARY KEY (id),
    CONSTRAINT fk_ai_conversations_candidate FOREIGN KEY (candidate_id)
        REFERENCES public.candidate_profiles (id) ON DELETE RESTRICT,
    CONSTRAINT ck_ai_conversations_next_turn CHECK (next_turn_no > 0)
);
CREATE INDEX idx_ai_conversations_candidate_updated
    ON jobi_ai.ai_conversations (candidate_id, updated_at DESC, id);

CREATE TABLE jobi_ai.ai_turns (
    id UUID NOT NULL,
    candidate_id UUID NOT NULL,
    conversation_id UUID,
    turn_no BIGINT NOT NULL,
    client_request_id UUID NOT NULL,
    request_hash CHAR(64),
    status VARCHAR(20) NOT NULL,
    profile_context_used BOOLEAN NOT NULL DEFAULT FALSE,
    filters JSONB NOT NULL DEFAULT '{}'::JSONB,
    model_usage JSONB NOT NULL DEFAULT '[]'::JSONB,
    reserved_cost_usd NUMERIC(14,6) NOT NULL DEFAULT 0,
    actual_cost_usd NUMERIC(14,6),
    failure_code VARCHAR(50),
    started_at TIMESTAMPTZ NOT NULL,
    deadline_at TIMESTAMPTZ NOT NULL,
    finished_at TIMESTAMPTZ,
    CONSTRAINT pk_ai_turns PRIMARY KEY (id),
    CONSTRAINT fk_ai_turns_candidate FOREIGN KEY (candidate_id)
        REFERENCES public.candidate_profiles (id) ON DELETE RESTRICT,
    -- Keep only redacted quota/usage records when the Candidate deletes a conversation.
    CONSTRAINT fk_ai_turns_conversation FOREIGN KEY (conversation_id)
        REFERENCES jobi_ai.ai_conversations (id) ON DELETE SET NULL,
    CONSTRAINT uk_ai_turns_number UNIQUE (conversation_id, turn_no),
    CONSTRAINT uk_ai_turns_request UNIQUE (conversation_id, client_request_id),
    CONSTRAINT ck_ai_turns_number CHECK (turn_no > 0),
    CONSTRAINT ck_ai_turns_status CHECK (status IN ('PROCESSING', 'COMPLETED', 'FAILED')),
    CONSTRAINT ck_ai_turns_hash CHECK (request_hash IS NULL OR request_hash ~ '^[0-9a-f]{64}$'),
    CONSTRAINT ck_ai_turns_json CHECK (jsonb_typeof(filters) = 'object' AND jsonb_typeof(model_usage) = 'array'),
    CONSTRAINT ck_ai_turns_cost CHECK (reserved_cost_usd >= 0 AND (actual_cost_usd IS NULL OR actual_cost_usd >= 0)),
    CONSTRAINT ck_ai_turns_deadline CHECK (deadline_at > started_at),
    CONSTRAINT ck_ai_turns_finish CHECK (
        (status = 'PROCESSING' AND finished_at IS NULL AND conversation_id IS NOT NULL)
        OR (status IN ('COMPLETED', 'FAILED') AND finished_at IS NOT NULL AND finished_at >= started_at)
    ),
    CONSTRAINT ck_ai_turns_redaction CHECK (
        (conversation_id IS NOT NULL AND request_hash IS NOT NULL)
        OR (conversation_id IS NULL AND request_hash IS NULL AND filters = '{}'::JSONB)
    )
);
CREATE UNIQUE INDEX uk_ai_turns_one_processing
    ON jobi_ai.ai_turns (conversation_id) WHERE status = 'PROCESSING';
CREATE INDEX idx_ai_turns_candidate_started ON jobi_ai.ai_turns (candidate_id, started_at DESC);
CREATE INDEX idx_ai_turns_started ON jobi_ai.ai_turns (started_at);
CREATE INDEX idx_ai_turns_processing_deadline ON jobi_ai.ai_turns (deadline_at) WHERE status = 'PROCESSING';

CREATE TABLE jobi_ai.ai_messages (
    id UUID NOT NULL,
    turn_id UUID NOT NULL,
    role VARCHAR(12) NOT NULL,
    content TEXT NOT NULL,
    answer_blocks JSONB NOT NULL DEFAULT '[]'::JSONB,
    grounding JSONB NOT NULL DEFAULT '[]'::JSONB,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT pk_ai_messages PRIMARY KEY (id),
    CONSTRAINT fk_ai_messages_turn FOREIGN KEY (turn_id) REFERENCES jobi_ai.ai_turns (id) ON DELETE CASCADE,
    CONSTRAINT uk_ai_messages_turn_role UNIQUE (turn_id, role),
    CONSTRAINT ck_ai_messages_role CHECK (role IN ('USER', 'ASSISTANT')),
    CONSTRAINT ck_ai_messages_arrays CHECK (jsonb_typeof(answer_blocks) = 'array' AND jsonb_typeof(grounding) = 'array'),
    CONSTRAINT ck_ai_messages_user_payload CHECK (
        role <> 'USER' OR (length(btrim(content)) > 0 AND answer_blocks = '[]'::JSONB AND grounding = '[]'::JSONB)
    )
);

CREATE TABLE jobi_ai.ai_job_chunks (
    id UUID NOT NULL,
    job_id UUID NOT NULL,
    index_version VARCHAR(120) NOT NULL,
    chunk_no INTEGER NOT NULL,
    content TEXT NOT NULL,
    content_hash CHAR(64) NOT NULL,
    source_fingerprint CHAR(64) NOT NULL,
    embedding_model VARCHAR(120) NOT NULL,
    embedding_dimensions INTEGER NOT NULL,
    embedding VECTOR(768) NOT NULL,
    embedded_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT pk_ai_job_chunks PRIMARY KEY (id),
    CONSTRAINT fk_ai_job_chunks_job FOREIGN KEY (job_id) REFERENCES public.jobs (id) ON DELETE RESTRICT,
    CONSTRAINT uk_ai_job_chunks_number UNIQUE (job_id, index_version, chunk_no),
    CONSTRAINT ck_ai_job_chunks_number CHECK (chunk_no >= 0),
    CONSTRAINT ck_ai_job_chunks_hashes CHECK (content_hash ~ '^[0-9a-f]{64}$' AND source_fingerprint ~ '^[0-9a-f]{64}$'),
    CONSTRAINT ck_ai_job_chunks_dimensions CHECK (embedding_dimensions = 768),
    CONSTRAINT ck_ai_job_chunks_vector_nonzero CHECK (vector_norm(embedding) > 0)
);
CREATE INDEX idx_ai_job_chunks_embedding_cosine
    ON jobi_ai.ai_job_chunks USING hnsw (embedding vector_cosine_ops)
    WITH (m = 16, ef_construction = 64);

CREATE TABLE jobi_ai.ai_index_tasks (
    id UUID NOT NULL,
    job_id UUID NOT NULL,
    index_version VARCHAR(120) NOT NULL,
    source_fingerprint CHAR(64) NOT NULL,
    status VARCHAR(20) NOT NULL,
    attempts INTEGER NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ NOT NULL,
    lease_until TIMESTAMPTZ,
    lease_token UUID,
    reserved_cost_usd NUMERIC(14,6) NOT NULL DEFAULT 0,
    actual_cost_usd NUMERIC(14,6),
    model_usage JSONB NOT NULL DEFAULT '[]'::JSONB,
    last_error_code VARCHAR(50),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT pk_ai_index_tasks PRIMARY KEY (id),
    CONSTRAINT fk_ai_index_tasks_job FOREIGN KEY (job_id) REFERENCES public.jobs (id) ON DELETE RESTRICT,
    CONSTRAINT ck_ai_index_tasks_status CHECK (status IN ('PENDING', 'PROCESSING', 'RETRY', 'COMPLETED', 'SKIPPED', 'FAILED')),
    CONSTRAINT ck_ai_index_tasks_attempts CHECK (attempts >= 0),
    CONSTRAINT ck_ai_index_tasks_hash CHECK (source_fingerprint ~ '^[0-9a-f]{64}$'),
    CONSTRAINT ck_ai_index_tasks_cost CHECK (reserved_cost_usd >= 0 AND (actual_cost_usd IS NULL OR actual_cost_usd >= 0)),
    CONSTRAINT ck_ai_index_tasks_usage CHECK (jsonb_typeof(model_usage) = 'array'),
    CONSTRAINT ck_ai_index_tasks_lease CHECK (
        (status = 'PROCESSING' AND lease_until IS NOT NULL AND lease_token IS NOT NULL AND lease_until > updated_at)
        OR (status <> 'PROCESSING' AND lease_until IS NULL AND lease_token IS NULL)
    )
);
CREATE INDEX idx_ai_index_tasks_job ON jobi_ai.ai_index_tasks (job_id);
CREATE UNIQUE INDEX uk_ai_index_tasks_active_source
    ON jobi_ai.ai_index_tasks (job_id, index_version, source_fingerprint)
    WHERE status IN ('PENDING', 'PROCESSING', 'RETRY');
CREATE INDEX idx_ai_index_tasks_ready ON jobi_ai.ai_index_tasks (next_attempt_at, created_at)
    WHERE status IN ('PENDING', 'RETRY');
CREATE INDEX idx_ai_index_tasks_lease ON jobi_ai.ai_index_tasks (lease_until) WHERE status = 'PROCESSING';

REVOKE ALL ON ALL TABLES IN SCHEMA jobi_ai FROM PUBLIC;
DO $permissions$
DECLARE api_role TEXT;
BEGIN
    FOREACH api_role IN ARRAY ARRAY['anon', 'authenticated'] LOOP
        IF EXISTS (SELECT 1 FROM pg_catalog.pg_roles WHERE rolname = api_role) THEN
            EXECUTE pg_catalog.format('REVOKE ALL ON SCHEMA jobi_ai FROM %I', api_role);
            EXECUTE pg_catalog.format('REVOKE ALL ON ALL TABLES IN SCHEMA jobi_ai FROM %I', api_role);
        END IF;
    END LOOP;
END;
$permissions$;

-- History deletion/retention must first remove messages and redact ai_turns filters/hash,
-- finish any processing turn, then remove conversations in the same transaction.
-- Minimal detached quota/usage records survive for at most 30 days so deletion
-- cannot reset the 20-questions/day limit. No business data or demo data is seeded.
