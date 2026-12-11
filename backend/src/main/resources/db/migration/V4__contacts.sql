CREATE TABLE contacts (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES workspaces(id) ON DELETE CASCADE,
    email_key VARCHAR(254) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE(workspace_id,id),
    UNIQUE(workspace_id,email_key),
    CHECK(email_key=lower(email_key))
);
CREATE TABLE job_contacts (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL,
    job_id UUID NOT NULL,
    contact_id UUID NOT NULL,
    display_name VARCHAR(160) NOT NULL,
    contact_role VARCHAR(120) NOT NULL,
    source_url VARCHAR(2048) NOT NULL,
    permitted BOOLEAN NOT NULL,
    active BOOLEAN NOT NULL DEFAULT true,
    review_state VARCHAR(16) NOT NULL DEFAULT 'PENDING' CHECK(review_state IN ('PENDING','APPROVED','REJECTED')),
    reviewed_by UUID REFERENCES users(id),
    reviewed_at TIMESTAMPTZ,
    review_reason VARCHAR(250),
    version BIGINT NOT NULL DEFAULT 0,
    observed_at TIMESTAMPTZ NOT NULL,
    UNIQUE(workspace_id,job_id,contact_id),
    FOREIGN KEY(workspace_id,job_id) REFERENCES jobs(workspace_id,id) ON DELETE CASCADE,
    FOREIGN KEY(workspace_id,contact_id) REFERENCES contacts(workspace_id,id) ON DELETE CASCADE,
    CHECK(review_state<>'APPROVED' OR (active AND permitted))
);
CREATE TABLE suppressions (
    workspace_id UUID NOT NULL,
    contact_id UUID NOT NULL,
    reason VARCHAR(250) NOT NULL,
    actor_id UUID NOT NULL REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY(workspace_id,contact_id),
    FOREIGN KEY(workspace_id,contact_id) REFERENCES contacts(workspace_id,id) ON DELETE CASCADE
);
ALTER TABLE jobs ADD COLUMN contact_capture_state VARCHAR(20) NOT NULL DEFAULT 'MISSING'
    CHECK(contact_capture_state IN ('MISSING','INVALID','UNPERMITTED','PENDING'));
CREATE INDEX job_contacts_review_idx ON job_contacts(workspace_id,review_state,id);
CREATE INDEX job_contacts_contact_idx ON job_contacts(workspace_id,contact_id);
