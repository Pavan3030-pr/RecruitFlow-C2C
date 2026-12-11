-- Execute as schema owner with runtime_role pointing to a dedicated test role.
SET ROLE :"runtime_role";
DO $$
DECLARE wid UUID:=gen_random_uuid(); uid UUID:=gen_random_uuid();
BEGIN
    IF has_table_privilege(current_user,'security_events','INSERT,UPDATE,DELETE,TRUNCATE')
        OR has_table_privilege(current_user,'memberships','UPDATE,DELETE,TRUNCATE')
        OR has_schema_privilege(current_user,'public','CREATE')
        OR has_table_privilege(current_user,'demo_signup_quota','INSERT,UPDATE,DELETE,TRUNCATE')
    THEN RAISE EXCEPTION 'Unsafe runtime grants'; END IF;
    INSERT INTO workspaces(id,name,mode) VALUES(wid,'Restricted role test','DEMO');
    INSERT INTO users(id,issuer,subject,display_name) VALUES(uid,'urn:recruitflow:demo',uid::text,'Synthetic runtime test');
    INSERT INTO memberships(workspace_id,user_id,role) VALUES(wid,uid,'OPERATOR');
    PERFORM seed_demo_outreach(wid);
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
