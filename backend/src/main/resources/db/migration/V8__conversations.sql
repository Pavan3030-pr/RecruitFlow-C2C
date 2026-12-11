-- Preserve existing initial submissions while allowing exactly one simulated follow-up.
ALTER TABLE drafts ADD COLUMN kind VARCHAR(16) NOT NULL DEFAULT 'INITIAL' CHECK(kind IN ('INITIAL','FOLLOW_UP'));
ALTER TABLE drafts ADD COLUMN parent_attempt_id UUID;
ALTER TABLE drafts ADD CONSTRAINT drafts_kind_parent CHECK((kind='INITIAL' AND parent_attempt_id IS NULL) OR (kind='FOLLOW_UP' AND parent_attempt_id IS NOT NULL));
ALTER TABLE drafts ADD CONSTRAINT drafts_kind_scope UNIQUE(workspace_id,id,kind);
ALTER TABLE send_attempts ADD COLUMN kind VARCHAR(16) NOT NULL DEFAULT 'INITIAL' CHECK(kind IN ('INITIAL','FOLLOW_UP'));
DO $$
DECLARE old_constraint TEXT;
BEGIN
    SELECT conname INTO STRICT old_constraint FROM pg_constraint
    WHERE conrelid='send_attempts'::regclass AND contype='u'
      AND pg_get_constraintdef(oid)='UNIQUE (workspace_id, candidate_id, job_id, contact_id, mode)';
    EXECUTE format('ALTER TABLE send_attempts DROP CONSTRAINT %I',old_constraint);
END;
$$;
ALTER TABLE send_attempts ADD CONSTRAINT send_attempts_kind_unique UNIQUE(workspace_id,candidate_id,job_id,contact_id,mode,kind);
ALTER TABLE send_attempts ADD CONSTRAINT send_attempts_kind_fk FOREIGN KEY(workspace_id,draft_id,kind) REFERENCES drafts(workspace_id,id,kind);
ALTER TABLE drafts ADD CONSTRAINT drafts_parent_attempt_fk FOREIGN KEY(workspace_id,parent_attempt_id) REFERENCES send_attempts(workspace_id,id);
CREATE UNIQUE INDEX drafts_followup_once_idx ON drafts(workspace_id,parent_attempt_id) WHERE parent_attempt_id IS NOT NULL;
CREATE TABLE conversation_events (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL,
    root_attempt_id UUID NOT NULL,
    observed_attempt_id UUID NOT NULL,
    event_key VARCHAR(128) NOT NULL,
    event_type VARCHAR(16) NOT NULL CHECK(event_type IN ('REPLIED','OPT_OUT')),
    actor_id UUID NOT NULL REFERENCES users(id),
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE(workspace_id,event_key),
    FOREIGN KEY(workspace_id,root_attempt_id) REFERENCES send_attempts(workspace_id,id),
    FOREIGN KEY(workspace_id,observed_attempt_id) REFERENCES send_attempts(workspace_id,id)
);
CREATE INDEX conversation_events_root_idx ON conversation_events(workspace_id,root_attempt_id,occurred_at,id);
