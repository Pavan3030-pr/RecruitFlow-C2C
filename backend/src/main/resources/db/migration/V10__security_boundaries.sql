-- A shared database quota survives process restarts and multiple instances.
CREATE TABLE demo_signup_quota (
    bucket TIMESTAMPTZ PRIMARY KEY,
    used INTEGER NOT NULL CHECK(used BETWEEN 1 AND 30)
);
CREATE FUNCTION acquire_demo_signup_slot() RETURNS BOOLEAN
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,public,pg_temp AS $$
DECLARE granted INTEGER;
BEGIN
    DELETE FROM public.demo_signup_quota WHERE bucket < date_trunc('minute',CURRENT_TIMESTAMP)-INTERVAL '10 minutes';
    INSERT INTO public.demo_signup_quota(bucket,used) VALUES(date_trunc('minute',CURRENT_TIMESTAMP),1)
    ON CONFLICT(bucket) DO UPDATE SET used=demo_signup_quota.used+1 WHERE demo_signup_quota.used<30
    RETURNING used INTO granted;
    RETURN granted IS NOT NULL;
END;
$$;
-- Security events are written by the trigger owner, not the restricted runtime role.
ALTER FUNCTION record_security_mutation() SECURITY DEFINER;
ALTER FUNCTION record_security_mutation() SET search_path=pg_catalog,public,pg_temp;
ALTER FUNCTION seed_demo_outreach(UUID) SECURITY DEFINER;
ALTER FUNCTION seed_demo_outreach(UUID) SET search_path=pg_catalog,public,pg_temp;
ALTER FUNCTION purge_expired_demo_workspaces(INTEGER) SECURITY DEFINER;
ALTER FUNCTION purge_expired_demo_workspaces(INTEGER) SET search_path=pg_catalog,public,pg_temp;
REVOKE EXECUTE ON FUNCTION acquire_demo_signup_slot() FROM PUBLIC;
REVOKE EXECUTE ON FUNCTION record_security_mutation() FROM PUBLIC;
REVOKE EXECUTE ON FUNCTION seed_demo_outreach(UUID) FROM PUBLIC;
REVOKE EXECUTE ON FUNCTION purge_expired_demo_workspaces(INTEGER) FROM PUBLIC;
REVOKE CREATE ON SCHEMA public FROM PUBLIC;
