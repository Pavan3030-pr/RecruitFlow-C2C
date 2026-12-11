CREATE TABLE resumes (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL,
    candidate_id UUID NOT NULL,
    original_text TEXT NOT NULL CHECK(length(original_text) BETWEEN 1 AND 20000),
    content_hash CHAR(64) NOT NULL,
    title VARCHAR(120) NOT NULL,
    created_by UUID NOT NULL REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE(workspace_id,candidate_id,id),
    UNIQUE(workspace_id,candidate_id,content_hash),
    FOREIGN KEY(workspace_id,candidate_id) REFERENCES candidates(workspace_id,id) ON DELETE CASCADE
);
CREATE TABLE resume_matches (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL,
    candidate_id UUID NOT NULL,
    resume_id UUID NOT NULL,
    job_id UUID NOT NULL,
    candidate_version BIGINT NOT NULL,
    job_version BIGINT NOT NULL,
    policy_version VARCHAR(32) NOT NULL,
    matched_skills TEXT NOT NULL,
    missing_skills TEXT NOT NULL,
    required_count INTEGER NOT NULL CHECK(required_count>=0),
    matched_count INTEGER NOT NULL CHECK(matched_count>=0 AND matched_count<=required_count),
    output_text TEXT NOT NULL CHECK(length(output_text)<=24000),
    output_hash CHAR(64) NOT NULL,
    approved_by UUID REFERENCES users(id),
    approved_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE(workspace_id,candidate_id,resume_id,id),
    FOREIGN KEY(workspace_id,candidate_id,resume_id) REFERENCES resumes(workspace_id,candidate_id,id) ON DELETE CASCADE,
    FOREIGN KEY(workspace_id,job_id) REFERENCES jobs(workspace_id,id)
);
CREATE INDEX resumes_scope_idx ON resumes(workspace_id,candidate_id,created_at DESC);
CREATE INDEX resume_matches_scope_idx ON resume_matches(workspace_id,candidate_id,resume_id,created_at DESC);
