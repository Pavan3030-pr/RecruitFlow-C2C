CREATE TABLE candidates (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES workspaces(id) ON DELETE CASCADE,
    display_name VARCHAR(160) NOT NULL,
    profile_summary VARCHAR(2000) NOT NULL,
    consent_state VARCHAR(16) NOT NULL CHECK(consent_state IN ('GRANTED','REVOKED')),
    synthetic BOOLEAN NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    UNIQUE(workspace_id,id)
);
CREATE TABLE templates (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES workspaces(id) ON DELETE CASCADE,
    name VARCHAR(120) NOT NULL,
    revision INTEGER NOT NULL CHECK(revision>0),
    subject_template VARCHAR(250) NOT NULL,
    body_template TEXT NOT NULL CHECK(length(body_template)<=12000),
    demo BOOLEAN NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE(workspace_id,id),
    UNIQUE(workspace_id,name,revision)
);
CREATE TABLE drafts (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES workspaces(id) ON DELETE CASCADE,
    job_id UUID NOT NULL,
    contact_id UUID NOT NULL,
    candidate_id UUID NOT NULL,
    state VARCHAR(16) NOT NULL CHECK(state IN ('DRAFT','APPROVED','SUBMITTED')),
    revision INTEGER NOT NULL CHECK(revision>0),
    created_by UUID NOT NULL REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE(workspace_id,id),
    UNIQUE(workspace_id,id,job_id,contact_id,candidate_id),
    FOREIGN KEY(workspace_id,job_id,contact_id) REFERENCES job_contacts(workspace_id,job_id,contact_id),
    FOREIGN KEY(workspace_id,candidate_id) REFERENCES candidates(workspace_id,id)
);
CREATE TABLE draft_revisions (
    workspace_id UUID NOT NULL,
    draft_id UUID NOT NULL,
    revision INTEGER NOT NULL CHECK(revision>0),
    template_id UUID NOT NULL,
    recipient VARCHAR(254) NOT NULL,
    subject VARCHAR(250) NOT NULL,
    body TEXT NOT NULL CHECK(length(body)<=12000),
    candidate_name VARCHAR(160) NOT NULL,
    candidate_summary VARCHAR(2000) NOT NULL,
    candidate_version BIGINT NOT NULL,
    contact_version BIGINT NOT NULL,
    job_version BIGINT NOT NULL,
    source_url VARCHAR(2048) NOT NULL,
    content_hash CHAR(64) NOT NULL,
    created_by UUID NOT NULL REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY(workspace_id,draft_id,revision),
    UNIQUE(workspace_id,draft_id,revision,content_hash),
    FOREIGN KEY(workspace_id,draft_id) REFERENCES drafts(workspace_id,id) ON DELETE CASCADE,
    FOREIGN KEY(workspace_id,template_id) REFERENCES templates(workspace_id,id)
);
CREATE TABLE approvals (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL,
    draft_id UUID NOT NULL,
    revision INTEGER NOT NULL,
    content_hash CHAR(64) NOT NULL,
    actor_id UUID NOT NULL REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    revoked_at TIMESTAMPTZ,
    UNIQUE(workspace_id,id),
    UNIQUE(workspace_id,id,draft_id,revision),
    FOREIGN KEY(workspace_id,draft_id,revision,content_hash) REFERENCES draft_revisions(workspace_id,draft_id,revision,content_hash)
);
CREATE UNIQUE INDEX approvals_active_idx ON approvals(workspace_id,draft_id) WHERE revoked_at IS NULL;
CREATE TABLE send_attempts (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL,
    draft_id UUID NOT NULL,
    revision INTEGER NOT NULL,
    approval_id UUID NOT NULL,
    job_id UUID NOT NULL,
    contact_id UUID NOT NULL,
    candidate_id UUID NOT NULL,
    mode VARCHAR(16) NOT NULL CHECK(mode='DEMO'),
    state VARCHAR(24) NOT NULL CHECK(state IN ('CLAIMED','SIMULATED','FAILED','UNKNOWN','PROVIDER_ACCEPTED')),
    idempotency_key VARCHAR(128) NOT NULL,
    request_hash CHAR(64) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    finished_at TIMESTAMPTZ,
    UNIQUE(workspace_id,id),
    UNIQUE(workspace_id,idempotency_key),
    UNIQUE(workspace_id,candidate_id,job_id,contact_id,mode),
    FOREIGN KEY(workspace_id,draft_id,job_id,contact_id,candidate_id) REFERENCES drafts(workspace_id,id,job_id,contact_id,candidate_id),
    FOREIGN KEY(workspace_id,approval_id,draft_id,revision) REFERENCES approvals(workspace_id,id,draft_id,revision)
);
CREATE INDEX send_attempts_recent_idx ON send_attempts(workspace_id,created_at DESC,id);
CREATE INDEX drafts_scope_idx ON drafts(workspace_id,job_id,contact_id);
CREATE FUNCTION seed_demo_outreach(wid UUID) RETURNS BOOLEAN LANGUAGE plpgsql AS $$
BEGIN
    IF NOT EXISTS(SELECT 1 FROM workspaces WHERE id=wid AND mode='DEMO') THEN RETURN FALSE; END IF;
    IF NOT EXISTS(SELECT 1 FROM candidates WHERE workspace_id=wid AND synthetic) THEN
        INSERT INTO candidates(id,workspace_id,display_name,profile_summary,consent_state,synthetic)
        VALUES(gen_random_uuid(),wid,'Demo Candidate','Synthetic Java and Spring Boot assessment profile; not a real applicant.','GRANTED',true);
    END IF;
    INSERT INTO templates(id,workspace_id,name,revision,subject_template,body_template,demo)
        VALUES(gen_random_uuid(),wid,'Demo introduction',1,'{{role}} - C2C inquiry',
        'Hello {{contact_name}},' || chr(10) || chr(10) || 'This is a synthetic assessment message about {{role}}. Candidate: {{candidate_name}}. {{candidate_summary}}' || chr(10) || 'Source: {{source_url}}' || chr(10) || 'No real application or external transmission.',true)
        ON CONFLICT(workspace_id,name,revision) DO NOTHING;
    RETURN TRUE;
END;
$$;
SELECT seed_demo_outreach(id) FROM workspaces WHERE mode='DEMO';
