-- Run as migration/schema owner AFTER Flyway migrations. psql -v runtime_role=... -f this_file
-- The login role must already exist and must not own the schema or inherit owner privileges.
REVOKE ALL ON SCHEMA public FROM :"runtime_role";
GRANT USAGE ON SCHEMA public TO :"runtime_role";
REVOKE ALL ON ALL TABLES IN SCHEMA public FROM :"runtime_role";
GRANT SELECT ON workspaces,users,memberships,discovery_runs,jobs,run_posts,contacts,job_contacts,suppressions,candidates,templates,drafts,draft_revisions,approvals,send_attempts,candidate_consent_events,resumes,resume_matches,conversation_events,security_events TO :"runtime_role";
GRANT INSERT ON discovery_runs,jobs,run_posts,contacts,job_contacts,suppressions,candidates,templates,drafts,draft_revisions,approvals,send_attempts,candidate_consent_events,resumes,resume_matches,conversation_events TO :"runtime_role";
GRANT UPDATE ON discovery_runs,jobs,job_contacts,candidates,drafts,approvals,resume_matches TO :"runtime_role";
-- A column-level UPDATE privilege is required by SELECT ... FOR UPDATE on workspaces.
GRANT UPDATE(name) ON workspaces TO :"runtime_role";
-- Required by the canonical-contact ON CONFLICT no-op update.
GRANT UPDATE(email_key) ON contacts TO :"runtime_role";
GRANT DELETE ON resumes TO :"runtime_role";
-- No direct write access to security_events or the quota table. Seed and purge run as migration owner.
GRANT EXECUTE ON FUNCTION acquire_demo_signup_slot(),provision_demo_workspace(UUID,UUID),purge_expired_demo_workspaces(INTEGER) TO :"runtime_role";
-- Dedicated Gmail connectivity test; no production provider secrets stored here.
GRANT SELECT,INSERT,UPDATE ON gmail_test_attempts TO :"runtime_role";

GRANT EXECUTE ON FUNCTION claim_assessment_owner(TEXT) TO :"runtime_role";
