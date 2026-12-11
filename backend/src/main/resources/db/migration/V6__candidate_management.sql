ALTER TABLE candidates ADD COLUMN created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP;
ALTER TABLE candidates ADD COLUMN updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP;
ALTER TABLE candidates ADD COLUMN deleted_at TIMESTAMPTZ;
ALTER TABLE candidates ADD COLUMN created_by UUID REFERENCES users(id);
ALTER TABLE candidates ADD CONSTRAINT candidates_deleted_consent_check CHECK(deleted_at IS NULL OR consent_state='REVOKED');
CREATE TABLE candidate_consent_events (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL,
    candidate_id UUID NOT NULL,
    actor_id UUID REFERENCES users(id),
    event VARCHAR(20) NOT NULL CHECK(event IN ('CREATED','GRANTED','REVOKED','DELETED')),
    reason VARCHAR(250) NOT NULL,
    candidate_version BIGINT NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY(workspace_id,candidate_id) REFERENCES candidates(workspace_id,id) ON DELETE CASCADE
);
CREATE INDEX candidate_events_scope_idx ON candidate_consent_events(workspace_id,candidate_id,occurred_at,id);
CREATE INDEX candidates_active_idx ON candidates(workspace_id,id) WHERE deleted_at IS NULL;
INSERT INTO candidate_consent_events(id,workspace_id,candidate_id,event,reason,candidate_version)
SELECT gen_random_uuid(),workspace_id,id,consent_state,'Imported synthetic consent state from V5',version FROM candidates;
CREATE FUNCTION record_seed_candidate_consent() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.created_by IS NULL AND NEW.synthetic THEN
        INSERT INTO candidate_consent_events(id,workspace_id,candidate_id,event,reason,candidate_version)
        VALUES(gen_random_uuid(),NEW.workspace_id,NEW.id,NEW.consent_state,'System seeded synthetic assessment candidate',NEW.version);
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER candidate_seed_consent AFTER INSERT ON candidates FOR EACH ROW EXECUTE FUNCTION record_seed_candidate_consent();
