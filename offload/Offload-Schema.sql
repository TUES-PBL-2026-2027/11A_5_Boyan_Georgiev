-- Offload / PBL Phase 1. Initial design for one studio per deployment.
-- Apply once to an empty PostgreSQL database. All timestamps include time zone.
BEGIN;

CREATE TABLE operator_account (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    login text NOT NULL UNIQUE CHECK (login = lower(btrim(login)) AND login <> '')
);

CREATE TABLE worker (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name text NOT NULL UNIQUE CHECK (btrim(name) <> ''),
    enabled boolean NOT NULL DEFAULT true,
    encoder_build text NOT NULL CHECK (btrim(encoder_build) <> ''),
    last_seen_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE media_file (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    sha256 text NOT NULL UNIQUE CHECK (sha256 ~ '^[0-9a-f]{64}$'),
    byte_count bigint NOT NULL CHECK (byte_count > 0),
    object_key text NOT NULL UNIQUE CHECK (btrim(object_key) <> '')
);

CREATE TABLE export_profile (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code text NOT NULL CHECK (btrim(code) <> ''),
    revision integer NOT NULL CHECK (revision > 0),
    width_px integer NOT NULL CHECK (width_px > 0 AND width_px % 2 = 0),
    height_px integer NOT NULL CHECK (height_px > 0 AND height_px % 2 = 0),
    video_kbps integer NOT NULL CHECK (video_kbps > 0),
    UNIQUE (code, revision)
);

CREATE TABLE batch (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    owner_id bigint NOT NULL REFERENCES operator_account(id),
    request_key uuid NOT NULL,
    title text NOT NULL CHECK (btrim(title) <> ''),
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (owner_id, request_key)
);

CREATE TABLE batch_source (
    batch_id bigint NOT NULL REFERENCES batch(id),
    source_no integer NOT NULL CHECK (source_no > 0),
    file_id bigint NOT NULL REFERENCES media_file(id),
    display_name text NOT NULL CHECK (btrim(display_name) <> ''),
    PRIMARY KEY (batch_id, source_no)
);

CREATE TABLE export_task (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    batch_id bigint NOT NULL,
    source_no integer NOT NULL,
    profile_id bigint NOT NULL REFERENCES export_profile(id),
    state text NOT NULL DEFAULT 'queued'
        CHECK (state IN ('queued', 'running', 'succeeded', 'failed')),
    FOREIGN KEY (batch_id, source_no) REFERENCES batch_source(batch_id, source_no),
    UNIQUE (batch_id, source_no, profile_id)
);
CREATE INDEX export_task_queue ON export_task(id) WHERE state = 'queued';

CREATE TABLE attempt (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    task_id bigint NOT NULL REFERENCES export_task(id),
    worker_id bigint NOT NULL REFERENCES worker(id),
    attempt_no integer NOT NULL CHECK (attempt_no > 0),
    state text NOT NULL CHECK (state IN ('active', 'succeeded', 'failed', 'expired')),
    started_at timestamptz NOT NULL DEFAULT now(),
    lease_until timestamptz NOT NULL,
    ended_at timestamptz,
    output_file_id bigint REFERENCES media_file(id),
    error_text text,
    UNIQUE (task_id, attempt_no),
    CHECK (lease_until > started_at),
    CHECK (ended_at IS NULL OR ended_at >= started_at),
    CHECK (
        (state = 'active' AND ended_at IS NULL AND output_file_id IS NULL AND error_text IS NULL)
        OR (state = 'succeeded' AND ended_at IS NOT NULL AND output_file_id IS NOT NULL AND error_text IS NULL)
        OR (state IN ('failed', 'expired') AND ended_at IS NOT NULL AND output_file_id IS NULL
            AND error_text IS NOT NULL AND btrim(error_text) <> '')
    )
);
CREATE UNIQUE INDEX one_active_attempt ON attempt(task_id) WHERE state = 'active';
CREATE UNIQUE INDEX one_worker_slot ON attempt(worker_id) WHERE state = 'active';
CREATE UNIQUE INDEX one_accepted_output ON attempt(task_id) WHERE state = 'succeeded';
CREATE INDEX expired_lease_lookup ON attempt(lease_until) WHERE state = 'active';

COMMIT;
