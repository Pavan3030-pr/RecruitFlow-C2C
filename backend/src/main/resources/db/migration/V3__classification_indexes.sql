-- Preserve V2 rows and immutable historical run decisions. Old PENDING records
-- remain pending until rediscovered under the new policy.
CREATE INDEX jobs_classification_recent_idx ON jobs(workspace_id,classification,published_at DESC NULLS LAST,id);
CREATE INDEX run_posts_decision_idx ON run_posts(workspace_id,run_id,decision_snapshot);
