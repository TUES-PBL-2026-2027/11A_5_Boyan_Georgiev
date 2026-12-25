-- V2: what the execution engine needs on top of the Phase 1 schema (engineering.md, last table).

-- Cancellation is an intention that is recorded first and confirmed by the machine later.
ALTER TABLE run
    ADD COLUMN cancel_requested_by text,
    ADD COLUMN cancel_requested_at timestamptz,
    ADD FOREIGN KEY (ws,cancel_requested_by) REFERENCES member,
    ADD CHECK ((cancel_requested_at IS NULL) = (cancel_requested_by IS NULL));

-- A retry is a human decision: it allows one more attempt, nothing retries by itself.
ALTER TABLE step
    ADD COLUMN attempts_allowed integer NOT NULL DEFAULT 1 CHECK (attempts_allowed > 0);

-- claim_key identifies one reservation: repeating a claim is safe, a stale worker is refused.
ALTER TABLE attempt
    ADD COLUMN claim_key uuid NOT NULL DEFAULT gen_random_uuid(),
    ADD COLUMN exit_code integer;
CREATE UNIQUE INDEX one_attempt_per_claim ON attempt(ws,machine_id,claim_key);

-- Same guard as in V1, plus: no start after a cancel request, no more attempts than allowed.
CREATE OR REPLACE FUNCTION check_dispatch() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    PERFORM 1 FROM run WHERE ws=NEW.ws AND id=NEW.run_id
        AND approved_at IS NOT NULL AND cancel_requested_at IS NULL FOR UPDATE;
    IF NOT FOUND THEN RAISE EXCEPTION 'Plan requires approval and must not be cancelled'; END IF;
    IF NEW.state <> 'active' OR EXISTS (
        SELECT 1 FROM attempt a WHERE (a.ws,a.run_id,a.seq)=(NEW.ws,NEW.run_id,NEW.seq)
        AND a.state='succeeded'
    ) OR NEW.no > (
        SELECT s.attempts_allowed FROM step s WHERE (s.ws,s.run_id,s.seq)=(NEW.ws,NEW.run_id,NEW.seq)
    ) THEN RAISE EXCEPTION 'Step cannot start'; END IF;
    IF EXISTS (
        SELECT 1 FROM dependency d WHERE (d.ws,d.run_id,d.seq)=(NEW.ws,NEW.run_id,NEW.seq)
        AND NOT EXISTS (SELECT 1 FROM attempt a
            WHERE (a.ws,a.run_id,a.seq)=(d.ws,d.run_id,d.requires_seq) AND a.state='succeeded')
    ) THEN RAISE EXCEPTION 'Prerequisite incomplete'; END IF;
    RETURN NEW;
END $$;
