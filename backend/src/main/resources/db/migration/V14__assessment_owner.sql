-- Fixed assessment owner workspace. Public demo identity functions remain unchanged.
INSERT INTO workspaces(id,name,mode) VALUES('7cd78218-50a9-4794-965a-15cd507f2e44','RecruitFlow authorized test','AUTHORIZED_TEST');

CREATE FUNCTION claim_assessment_owner(provider_subject TEXT) RETURNS BOOLEAN
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,public,pg_temp AS $$
DECLARE owner_id UUID; existing_subject TEXT;
BEGIN
 IF provider_subject IS NULL OR length(trim(provider_subject))=0 OR length(provider_subject)>255 THEN RETURN FALSE; END IF;
 PERFORM pg_advisory_xact_lock(190019,14);
 SELECT u.subject INTO existing_subject
 FROM public.memberships m JOIN public.users u ON u.id=m.user_id
 WHERE m.workspace_id='7cd78218-50a9-4794-965a-15cd507f2e44' AND m.role='OWNER' AND u.issuer='https://www.linkedin.com';
 IF FOUND THEN RETURN existing_subject=provider_subject; END IF;
 IF EXISTS(SELECT 1 FROM public.memberships WHERE workspace_id='7cd78218-50a9-4794-965a-15cd507f2e44') THEN RETURN FALSE; END IF;
 IF EXISTS(SELECT 1 FROM public.users WHERE issuer='https://www.linkedin.com' AND subject=provider_subject) THEN RETURN FALSE; END IF;
 owner_id=gen_random_uuid();
 INSERT INTO public.users(id,issuer,subject,display_name) VALUES(owner_id,'https://www.linkedin.com',provider_subject,'Assessment owner');
 INSERT INTO public.memberships(workspace_id,user_id,role) VALUES('7cd78218-50a9-4794-965a-15cd507f2e44',owner_id,'OWNER');
 RETURN TRUE;
END;
$$;
REVOKE EXECUTE ON FUNCTION claim_assessment_owner(TEXT) FROM PUBLIC;

-- This is explicitly a sample, not an employer-supplied template.
INSERT INTO templates(id,workspace_id,name,revision,subject_template,body_template,demo)
VALUES(gen_random_uuid(),'7cd78218-50a9-4794-965a-15cd507f2e44','Assessment sample (not employer-provided)',1,
'{{role}} - C2C inquiry','Hello {{contact_name}},' || chr(10) || 'I would like to discuss the {{role}} opportunity. Candidate: {{candidate_name}}. {{candidate_summary}}' || chr(10) || 'Source: {{source_url}}' || chr(10) || 'Please review this sample before use.',false);
