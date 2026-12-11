-- Dedicated single-message connectivity test; never used for recruiting or bulk delivery.
CREATE TABLE gmail_test_attempts (
    workspace_id UUID PRIMARY KEY REFERENCES workspaces(id) ON DELETE CASCADE,
    id UUID NOT NULL UNIQUE,
    actor_id UUID NOT NULL,
    state VARCHAR(24) NOT NULL CHECK(state IN ('CLAIMED','PROVIDER_ACCEPTED','UNKNOWN')),
    provider_message_id VARCHAR(128),
    provider_thread_id VARCHAR(128),
    reply_observed BOOLEAN NOT NULL DEFAULT false,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    checked_at TIMESTAMPTZ,
    FOREIGN KEY(workspace_id,actor_id) REFERENCES memberships(workspace_id,user_id),
    CHECK((state='PROVIDER_ACCEPTED') = (provider_message_id IS NOT NULL AND provider_thread_id IS NOT NULL))
);
