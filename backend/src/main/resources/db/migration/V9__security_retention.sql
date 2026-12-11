-- Transactional metadata audit, no request bodies, email addresses or free-form text.
CREATE TABLE security_events (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workspace_id UUID NOT NULL REFERENCES workspaces(id) ON DELETE CASCADE,
    action VARCHAR(48) NOT NULL,
    reference_id UUID NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX security_events_recent_idx ON security_events(workspace_id,occurred_at DESC,id);
CREATE FUNCTION record_security_mutation() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE action_name TEXT; ref UUID;
BEGIN
    IF TG_TABLE_NAME='memberships' THEN
        IF TG_OP='DELETE' THEN
            -- Avoid inserting into a workspace already being purged by cascading deletion.
            INSERT INTO security_events(workspace_id,action,reference_id)
            SELECT id,'MEMBERSHIP_REMOVED',OLD.user_id FROM workspaces WHERE id=OLD.workspace_id;
            RETURN OLD;
        END IF;
        IF TG_OP='UPDATE' AND NEW.role=OLD.role THEN RETURN NEW; END IF;
        action_name:='MEMBERSHIP_'||TG_OP; ref:=NEW.user_id;
    ELSIF TG_TABLE_NAME='job_contacts' THEN
        IF TG_OP='UPDATE' AND NEW.review_state=OLD.review_state AND NEW.active=OLD.active AND NEW.permitted=OLD.permitted THEN RETURN NEW; END IF;
        action_name:='CONTACT_STATE_'||NEW.review_state; ref:=NEW.id;
    ELSIF TG_TABLE_NAME='draft_revisions' THEN
        action_name:='DRAFT_REVISION_CREATED'; ref:=NEW.draft_id;
    ELSIF TG_TABLE_NAME='approvals' THEN
        IF TG_OP='UPDATE' AND NEW.revoked_at IS NOT DISTINCT FROM OLD.revoked_at THEN RETURN NEW; END IF;
        action_name:=CASE WHEN NEW.revoked_at IS NULL THEN 'DRAFT_APPROVED' ELSE 'DRAFT_APPROVAL_REVOKED' END; ref:=NEW.draft_id;
    ELSIF TG_TABLE_NAME='send_attempts' THEN
        action_name:='LOCAL_ATTEMPT_'||NEW.state; ref:=NEW.id;
    ELSIF TG_TABLE_NAME='candidate_consent_events' THEN
        action_name:='CONSENT_'||NEW.event; ref:=NEW.candidate_id;
    ELSIF TG_TABLE_NAME='suppressions' THEN
        action_name:='MAILBOX_SUPPRESSED'; ref:=NEW.contact_id;
    ELSIF TG_TABLE_NAME='resume_matches' THEN
        IF TG_OP='UPDATE' AND NEW.approved_at IS NOT DISTINCT FROM OLD.approved_at THEN RETURN NEW; END IF;
        action_name:=CASE WHEN NEW.approved_at IS NULL THEN 'RESUME_MATCH_CREATED' ELSE 'RESUME_MATCH_APPROVED' END; ref:=NEW.id;
    ELSE RAISE EXCEPTION 'Unsupported security audit table';
    END IF;
    INSERT INTO security_events(workspace_id,action,reference_id) VALUES(NEW.workspace_id,action_name,ref);
    RETURN NEW;
END;
$$;
CREATE TRIGGER security_membership AFTER INSERT OR UPDATE OR DELETE ON memberships FOR EACH ROW EXECUTE FUNCTION record_security_mutation();
CREATE TRIGGER security_contact AFTER INSERT OR UPDATE ON job_contacts FOR EACH ROW EXECUTE FUNCTION record_security_mutation();
CREATE TRIGGER security_revision AFTER INSERT ON draft_revisions FOR EACH ROW EXECUTE FUNCTION record_security_mutation();
CREATE TRIGGER security_approval AFTER INSERT OR UPDATE ON approvals FOR EACH ROW EXECUTE FUNCTION record_security_mutation();
CREATE TRIGGER security_attempt AFTER INSERT ON send_attempts FOR EACH ROW EXECUTE FUNCTION record_security_mutation();
CREATE TRIGGER security_consent AFTER INSERT ON candidate_consent_events FOR EACH ROW EXECUTE FUNCTION record_security_mutation();
CREATE TRIGGER security_suppression AFTER INSERT ON suppressions FOR EACH ROW EXECUTE FUNCTION record_security_mutation();
CREATE TRIGGER security_resume_match AFTER INSERT OR UPDATE ON resume_matches FOR EACH ROW EXECUTE FUNCTION record_security_mutation();

-- Explicit maintenance routine; only expired synthetic workspaces, no live workspace deletion.
CREATE FUNCTION purge_expired_demo_workspaces(batch_size INTEGER) RETURNS INTEGER LANGUAGE plpgsql AS $$
DECLARE wid UUID; removed INTEGER:=0; demo_users UUID[];
BEGIN
    IF batch_size IS NULL OR batch_size<1 OR batch_size>100 THEN RAISE EXCEPTION 'Invalid purge batch size'; END IF;
    FOR wid IN SELECT id FROM workspaces WHERE mode='DEMO' AND created_at<=CURRENT_TIMESTAMP-INTERVAL '30 days'
        ORDER BY created_at,id LIMIT batch_size FOR UPDATE SKIP LOCKED
    LOOP
        SELECT array_agg(user_id) INTO demo_users FROM memberships WHERE workspace_id=wid;
        DELETE FROM conversation_events WHERE workspace_id=wid;
        DELETE FROM send_attempts WHERE workspace_id=wid AND kind='FOLLOW_UP';
        DELETE FROM approvals WHERE workspace_id=wid AND draft_id IN (SELECT id FROM drafts WHERE workspace_id=wid AND kind='FOLLOW_UP');
        DELETE FROM drafts WHERE workspace_id=wid AND kind='FOLLOW_UP';
        DELETE FROM send_attempts WHERE workspace_id=wid;
        DELETE FROM approvals WHERE workspace_id=wid;
        DELETE FROM drafts WHERE workspace_id=wid;
        DELETE FROM resumes WHERE workspace_id=wid;
        DELETE FROM discovery_runs WHERE workspace_id=wid;
        DELETE FROM workspaces WHERE id=wid;
        DELETE FROM users u WHERE u.id=ANY(demo_users) AND u.issuer='urn:recruitflow:demo'
          AND NOT EXISTS(SELECT 1 FROM memberships m WHERE m.user_id=u.id)
          AND NOT EXISTS(SELECT 1 FROM candidate_consent_events c WHERE c.actor_id=u.id)
          AND NOT EXISTS(SELECT 1 FROM security_events s WHERE s.reference_id=u.id);
        removed:=removed+1;
    END LOOP;
    RETURN removed;
END;
$$;
CREATE INDEX demo_expiry_idx ON workspaces(created_at,id) WHERE mode='DEMO';
