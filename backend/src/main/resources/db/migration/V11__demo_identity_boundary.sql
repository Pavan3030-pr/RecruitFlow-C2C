-- Restrict identity provisioning to synthetic operators. No arbitrary role, issuer or mode input.
CREATE FUNCTION provision_demo_workspace(wid UUID,uid UUID) RETURNS BOOLEAN
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,public,pg_temp AS $$
BEGIN
    IF wid IS NULL OR uid IS NULL THEN RETURN FALSE; END IF;
    PERFORM pg_advisory_xact_lock(190019,1);
    IF (SELECT count(*) FROM public.workspaces WHERE mode='DEMO')>=1000 THEN RETURN FALSE; END IF;
    INSERT INTO public.workspaces(id,name,mode) VALUES(wid,'Assessment workspace','DEMO');
    INSERT INTO public.users(id,issuer,subject,display_name) VALUES(uid,'urn:recruitflow:demo',uid::text,'Demo operator');
    INSERT INTO public.memberships(workspace_id,user_id,role) VALUES(wid,uid,'OPERATOR');
    PERFORM public.seed_demo_outreach(wid);
    RETURN TRUE;
END;
$$;
REVOKE EXECUTE ON FUNCTION provision_demo_workspace(UUID,UUID) FROM PUBLIC;
