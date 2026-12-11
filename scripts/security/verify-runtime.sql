-- Execute as schema owner with runtime_role pointing to a dedicated test role.
SET ROLE :"runtime_role";
DO $$
DECLARE wid UUID:=gen_random_uuid(); uid UUID:=gen_random_uuid();
BEGIN
    IF has_table_privilege(current_user,'security_events','INSERT,UPDATE,DELETE,TRUNCATE')
        OR has_table_privilege(current_user,'memberships','INSERT,UPDATE,DELETE,TRUNCATE')
        OR has_table_privilege(current_user,'users','INSERT,UPDATE,DELETE,TRUNCATE')
        OR has_column_privilege(current_user,'workspaces','mode','UPDATE')
        OR has_column_privilege(current_user,'workspaces','created_at','UPDATE')
        OR has_schema_privilege(current_user,'public','CREATE')
        OR has_table_privilege(current_user,'demo_signup_quota','INSERT,UPDATE,DELETE,TRUNCATE')
    THEN RAISE EXCEPTION 'Unsafe runtime grants'; END IF;
    IF NOT provision_demo_workspace(wid,uid) THEN RAISE EXCEPTION 'Demo provision failed'; END IF;
    IF NOT EXISTS(SELECT 1 FROM memberships WHERE workspace_id=wid AND user_id=uid AND role='OPERATOR') THEN RAISE EXCEPTION 'Invalid provisioned role'; END IF;
    PERFORM id FROM workspaces WHERE id=wid FOR UPDATE;
    IF NOT EXISTS(SELECT 1 FROM security_events WHERE workspace_id=wid AND action='MEMBERSHIP_INSERT') THEN RAISE EXCEPTION 'Missing audit trigger'; END IF;
    IF NOT EXISTS(SELECT 1 FROM candidates WHERE workspace_id=wid AND synthetic) THEN RAISE EXCEPTION 'Seed failed'; END IF;
    BEGIN
        DELETE FROM security_events WHERE workspace_id=wid;
        RAISE EXCEPTION 'Audit deletion unexpectedly allowed';
    EXCEPTION WHEN insufficient_privilege THEN NULL; END;
    BEGIN
        UPDATE memberships SET role='OWNER' WHERE workspace_id=wid;
        RAISE EXCEPTION 'Membership escalation unexpectedly allowed';
    EXCEPTION WHEN insufficient_privilege THEN NULL; END;
    IF NOT acquire_demo_signup_slot() THEN RAISE EXCEPTION 'Quota unavailable'; END IF;
END;
$$;
RESET ROLE;
