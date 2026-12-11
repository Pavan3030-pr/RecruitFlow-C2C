CREATE TABLE discovery_runs (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES workspaces(id) ON DELETE CASCADE,
    actor_id UUID NOT NULL REFERENCES users(id),
    source VARCHAR(32) NOT NULL CHECK (source IN ('DEMO','APPROVED')),
    query VARCHAR(120) NOT NULL,
    clock_at TIMESTAMPTZ NOT NULL,
    status VARCHAR(16) NOT NULL CHECK (status IN ('RUNNING','COMPLETED','PARTIAL','FAILED')),
    error_code VARCHAR(64),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at TIMESTAMPTZ,
    UNIQUE(workspace_id,id),
    FOREIGN KEY(workspace_id,actor_id) REFERENCES memberships(workspace_id,user_id)
);
CREATE TABLE jobs (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES workspaces(id) ON DELETE CASCADE,
    source VARCHAR(32) NOT NULL CHECK(source IN ('DEMO','APPROVED')),
    external_id VARCHAR(160) NOT NULL,
    source_url VARCHAR(2048),
    title VARCHAR(250) NOT NULL,
    description TEXT NOT NULL CHECK(length(description)<=12000),
    published_at TIMESTAMPTZ,
    country VARCHAR(2),
    region VARCHAR(160),
    contract_evidence VARCHAR(250) NOT NULL,
    classification VARCHAR(16) NOT NULL DEFAULT 'PENDING' CHECK(classification IN ('PENDING','ELIGIBLE','REVIEW','REJECTED')),
    reason_codes TEXT NOT NULL DEFAULT '',
    source_mode VARCHAR(32) NOT NULL CHECK(source_mode IN ('DEMO','AUTHORIZED_TEST')),
    last_seen_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    UNIQUE(workspace_id,source,external_id),
    UNIQUE(workspace_id,id),
    CHECK ((source='DEMO' AND source_mode='DEMO') OR (source='APPROVED' AND source_mode='AUTHORIZED_TEST'))
);
CREATE TABLE run_posts (
    workspace_id UUID NOT NULL,
    run_id UUID NOT NULL,
    job_id UUID NOT NULL,
    decision_snapshot VARCHAR(16) NOT NULL CHECK(decision_snapshot IN ('PENDING','ELIGIBLE','REVIEW','REJECTED')),
    reasons_snapshot TEXT NOT NULL DEFAULT '',
    observed_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY(workspace_id,run_id,job_id),
    FOREIGN KEY(workspace_id,run_id) REFERENCES discovery_runs(workspace_id,id) ON DELETE CASCADE,
    FOREIGN KEY(workspace_id,job_id) REFERENCES jobs(workspace_id,id) ON DELETE CASCADE
);
CREATE INDEX discovery_runs_recent_idx ON discovery_runs(workspace_id,created_at DESC,id);
CREATE INDEX jobs_recent_idx ON jobs(workspace_id,published_at DESC NULLS LAST,id);
CREATE INDEX run_posts_job_idx ON run_posts(workspace_id,job_id);
