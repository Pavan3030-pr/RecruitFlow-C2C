package com.recruitflow.outreach;

import com.recruitflow.identity.WorkspacePrincipal;
import com.recruitflow.candidates.ResumeMatcher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.sql.*;
import java.time.*;
import java.util.*;

@Service
public class OutreachService {
    private final JdbcTemplate jdbc;
    private final Clock clock;
    public OutreachService(JdbcTemplate jdbc,Clock clock){this.jdbc=jdbc;this.clock=clock;}
    public record Template(UUID id,String name,int revision,String subject,String body,boolean demo){}
    public record Candidate(UUID id,String name,String summary,String consentState,boolean synthetic,long version){}
    public record Draft(UUID id,UUID jobId,UUID contactId,UUID candidateId,UUID templateId,int revision,String state,String recipient,
        String subject,String body,String candidateName,String candidateSummary,long candidateVersion,long contactVersion,long jobVersion,String sourceUrl,String contentHash,String kind,UUID parentAttemptId){}
    public record Attempt(UUID id,UUID draftId,int revision,String mode,String state,Instant createdAt,Instant finishedAt,String kind){}
    public record Page<T>(List<T> items,String nextCursor){}
    private record Evidence(String recipient,String contactName,String jobTitle,String description,String sourceUrl,long contactVersion,long jobVersion,Candidate candidate){}
    private void op(WorkspacePrincipal p){if(!Set.of("OWNER","OPERATOR").contains(p.role()))throw new ResponseStatusException(HttpStatus.FORBIDDEN);}
    private void demo(WorkspacePrincipal p){if(!"DEMO".equals(p.workspaceMode()))throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"External delivery is not configured");}
    private void lock(WorkspacePrincipal p){
        jdbc.queryForObject("SELECT id FROM workspaces WHERE id=? FOR UPDATE",UUID.class,p.workspaceId());
        var roles=jdbc.queryForList("SELECT role FROM memberships WHERE workspace_id=? AND user_id=?",String.class,p.workspaceId(),p.userId());
        if(roles.size()!=1||!roles.getFirst().equals(p.role()))throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }
    private static <T> T one(List<T> rows){if(rows.size()!=1)throw new ResponseStatusException(HttpStatus.NOT_FOUND);return rows.getFirst();}
    private static UUID id(ResultSet r,String key)throws SQLException{return r.getObject(key,UUID.class);}
    private static Instant instant(ResultSet r,String key)throws SQLException{var t=r.getObject(key,OffsetDateTime.class);return t==null?null:t.toInstant();}
    private static Template template(ResultSet r,int n)throws SQLException{return new Template(id(r,"id"),r.getString("name"),r.getInt("revision"),r.getString("subject_template"),r.getString("body_template"),r.getBoolean("demo"));}
    private static Candidate candidate(ResultSet r,int n)throws SQLException{return new Candidate(id(r,"id"),r.getString("display_name"),r.getString("profile_summary"),r.getString("consent_state"),r.getBoolean("synthetic"),r.getLong("version"));}
    private static Draft draft(ResultSet r,int n)throws SQLException{return new Draft(id(r,"id"),id(r,"job_id"),id(r,"contact_id"),id(r,"candidate_id"),id(r,"template_id"),r.getInt("revision"),r.getString("state"),r.getString("recipient"),r.getString("subject"),r.getString("body"),r.getString("candidate_name"),r.getString("candidate_summary"),r.getLong("candidate_version"),r.getLong("contact_version"),r.getLong("job_version"),r.getString("source_url"),r.getString("content_hash"),r.getString("kind"),id(r,"parent_attempt_id"));}
    private static Attempt attempt(ResultSet r,int n)throws SQLException{return new Attempt(id(r,"id"),id(r,"draft_id"),r.getInt("revision"),r.getString("mode"),r.getString("state"),instant(r,"created_at"),instant(r,"finished_at"),r.getString("kind"));}
    @Transactional(readOnly=true)
    public List<Template> templates(WorkspacePrincipal p){return jdbc.query("SELECT * FROM templates WHERE workspace_id=? ORDER BY name,revision DESC LIMIT 100",OutreachService::template,p.workspaceId());}
    @Transactional(readOnly=true)
    public List<Candidate> candidates(WorkspacePrincipal p){return jdbc.query("SELECT * FROM candidates WHERE workspace_id=? AND deleted_at IS NULL ORDER BY id LIMIT 100",OutreachService::candidate,p.workspaceId());}
    @Transactional
    public Template createTemplate(WorkspacePrincipal p,String name,String subject,String body){
        // Only owners create template revisions; demo operator uses supplied labelled template.
        if(!"OWNER".equals(p.role()))throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        if(!Set.of("DEMO","AUTHORIZED_TEST").contains(p.workspaceMode()))throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        if(name==null||name.isBlank()||name.length()>120||name.chars().anyMatch(Character::isISOControl))throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        TemplateRenderer.validateTemplate(subject,body);lock(p);
        Integer revision=jdbc.queryForObject("SELECT coalesce(max(revision),0)+1 FROM templates WHERE workspace_id=? AND name=?",Integer.class,p.workspaceId(),name.trim());
        UUID id=UUID.randomUUID();
        jdbc.update("INSERT INTO templates(id,workspace_id,name,revision,subject_template,body_template,demo) VALUES(?,?,?,?,?,?,?)",id,p.workspaceId(),name.trim(),revision,subject,body,"DEMO".equals(p.workspaceMode()));
        return new Template(id,name.trim(),revision,subject,body,"DEMO".equals(p.workspaceMode()));
    }
    private Evidence evidence(WorkspacePrincipal p,UUID job,UUID contact,UUID candidate){
        var c=one(jdbc.query("SELECT * FROM candidates WHERE workspace_id=? AND id=? AND deleted_at IS NULL",OutreachService::candidate,p.workspaceId(),candidate));
        if(!"GRANTED".equals(c.consentState())||!c.synthetic())throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"Candidate consent or mode invalid");
        Instant now=clock.instant();
        return one(jdbc.query("""
            SELECT jc.*,j.title,j.description,j.version AS job_version,j.classification,j.published_at,j.source_mode,c.email_key,
                   (s.contact_id IS NOT NULL) AS suppressed
            FROM job_contacts jc JOIN jobs j ON j.workspace_id=jc.workspace_id AND j.id=jc.job_id
            JOIN contacts c ON c.workspace_id=jc.workspace_id AND c.id=jc.contact_id
            LEFT JOIN suppressions s ON s.workspace_id=jc.workspace_id AND s.contact_id=jc.contact_id
            WHERE jc.workspace_id=? AND jc.job_id=? AND jc.contact_id=?
            """,(r,n)->{
                Instant pub=instant(r,"published_at");String email=r.getString("email_key");
                if(!r.getBoolean("active")||!r.getBoolean("permitted")||r.getBoolean("suppressed")||
                    !"APPROVED".equals(r.getString("review_state"))||!"ELIGIBLE".equals(r.getString("classification"))||
                    pub==null||pub.isAfter(now)||pub.isBefore(now.minus(Duration.ofHours(24)))||
                    !"DEMO".equals(r.getString("source_mode"))||!email.endsWith("@example.invalid"))
                    throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"Contact, job or source not eligible");
                return new Evidence(email,r.getString("display_name"),r.getString("title"),r.getString("description"),r.getString("source_url"),r.getLong("version"),r.getLong("job_version"),c);
            },p.workspaceId(),job,contact));
    }
    private String hash(UUID draft,int revision,UUID template,Evidence e,String subject,String body){
        return TemplateRenderer.hash(draft.toString(),Integer.toString(revision),template.toString(),e.recipient(),subject,body,e.candidate().id().toString(),e.candidate().name(),e.candidate().summary(),Long.toString(e.candidate().version()),Long.toString(e.contactVersion()),Long.toString(e.jobVersion()),e.sourceUrl());
    }
    private void revision(WorkspacePrincipal p,UUID draft,int rev,UUID template,Evidence e,String subject,String body){
        TemplateRenderer.validate(subject,body,true);
        jdbc.update("""
            INSERT INTO draft_revisions(workspace_id,draft_id,revision,template_id,recipient,subject,body,candidate_name,candidate_summary,candidate_version,contact_version,job_version,source_url,content_hash,created_by)
            VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
            """,p.workspaceId(),draft,rev,template,e.recipient(),subject,body,e.candidate().name(),e.candidate().summary(),e.candidate().version(),e.contactVersion(),e.jobVersion(),e.sourceUrl(),hash(draft,rev,template,e,subject,body),p.userId());
    }
    @Transactional(readOnly=true)
    public Draft read(WorkspacePrincipal p,UUID id){
        return one(jdbc.query("""
            SELECT d.*,r.template_id,r.recipient,r.subject,r.body,r.candidate_name,r.candidate_summary,r.candidate_version,r.contact_version,r.job_version,r.source_url,r.content_hash
            FROM drafts d JOIN draft_revisions r ON r.workspace_id=d.workspace_id AND r.draft_id=d.id AND r.revision=d.revision
            WHERE d.workspace_id=? AND d.id=?
            """,OutreachService::draft,p.workspaceId(),id));
    }
    @Transactional
    public Draft create(WorkspacePrincipal p,UUID job,UUID contact,UUID candidate,UUID template){
        op(p);demo(p);if(job==null||contact==null||candidate==null||template==null)throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        lock(p);var e=evidence(p,job,contact,candidate);
        var t=one(jdbc.query("SELECT * FROM templates WHERE workspace_id=? AND id=? AND demo",OutreachService::template,p.workspaceId(),template));
        var values=Map.of("role",e.jobTitle(),"contact_name",e.contactName(),"candidate_name",e.candidate().name(),"candidate_summary",e.candidate().summary(),"source_url",e.sourceUrl());
        String subject=TemplateRenderer.render(t.subject(),values),body=TemplateRenderer.render(t.body(),values);
        body=TemplateRenderer.withJobHook(body,ResumeMatcher.requiredTechnologies(e.description()));
        UUID id=UUID.randomUUID();
        jdbc.update("INSERT INTO drafts(id,workspace_id,job_id,contact_id,candidate_id,state,revision,created_by) VALUES(?,?,?,?,?,'DRAFT',1,?)",id,p.workspaceId(),job,contact,candidate,p.userId());
        revision(p,id,1,template,e,subject,body);return read(p,id);
    }
    @Transactional
    public List<Draft> prepareBatch(WorkspacePrincipal p,UUID job,UUID contact,List<UUID> candidateIds,UUID template){
        op(p);demo(p);
        if(candidateIds==null||candidateIds.isEmpty()||candidateIds.size()>10||candidateIds.stream().anyMatch(Objects::isNull)||new HashSet<>(candidateIds).size()!=candidateIds.size())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Select 1–10 distinct consenting synthetic candidates");
        if(job==null||contact==null||template==null)throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        lock(p);
        List<Draft> result=new ArrayList<>();
        for(UUID candidate:candidateIds){
            evidence(p,job,contact,candidate);
            if(Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM send_attempts WHERE workspace_id=? AND job_id=? AND contact_id=? AND candidate_id=? AND kind='INITIAL')",Boolean.class,p.workspaceId(),job,contact,candidate)))throw new ResponseStatusException(HttpStatus.CONFLICT,"Candidate already submitted for this association");
            var existing=jdbc.queryForList("SELECT id FROM drafts WHERE workspace_id=? AND job_id=? AND contact_id=? AND candidate_id=? AND kind='INITIAL' AND state<>'SUBMITTED' ORDER BY created_at DESC LIMIT 1",UUID.class,p.workspaceId(),job,contact,candidate);
            if(!existing.isEmpty()){var saved=read(p,existing.getFirst());if(!saved.templateId().equals(template))throw new ResponseStatusException(HttpStatus.CONFLICT,"Existing draft has a different template; review individually");result.add(saved);continue;}
            result.add(create(p,job,contact,candidate,template));
        }
        return List.copyOf(result);
    }
    private void verifyRevision(Draft d,Integer revision,String hash){
        if(revision==null||revision!=d.revision()||hash==null||!hash.equals(d.contentHash()))throw new ResponseStatusException(HttpStatus.CONFLICT,"Draft revision changed");
    }
    private void current(WorkspacePrincipal p,Draft d){
        if("FOLLOW_UP".equals(d.kind()))followupAllowed(p,d.parentAttemptId());
        var e=evidence(p,d.jobId(),d.contactId(),d.candidateId());
        if(!hash(d.id(),d.revision(),d.templateId(),e,d.subject(),d.body()).equals(d.contentHash()))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Source or candidate evidence changed; create a new revision");
    }
    @Transactional
    public Draft edit(WorkspacePrincipal p,UUID id,Integer expectedRevision,String expectedHash,String subject,String body){
        op(p);demo(p);lock(p);var d=read(p,id);verifyRevision(d,expectedRevision,expectedHash);
        if("SUBMITTED".equals(d.state()))throw new ResponseStatusException(HttpStatus.CONFLICT);
        if("FOLLOW_UP".equals(d.kind()))followupAllowed(p,d.parentAttemptId());
        var e=evidence(p,d.jobId(),d.contactId(),d.candidateId());
        jdbc.update("UPDATE approvals SET revoked_at=CURRENT_TIMESTAMP WHERE workspace_id=? AND draft_id=? AND revoked_at IS NULL",p.workspaceId(),id);
        int rev=d.revision()+1;revision(p,id,rev,d.templateId(),e,subject,body);
        jdbc.update("UPDATE drafts SET state='DRAFT',revision=? WHERE workspace_id=? AND id=?",rev,p.workspaceId(),id);
        return read(p,id);
    }
    @Transactional
    public Draft approve(WorkspacePrincipal p,UUID id,Integer revision,String hash){
        op(p);demo(p);lock(p);var d=read(p,id);verifyRevision(d,revision,hash);current(p,d);
        if("SUBMITTED".equals(d.state()))throw new ResponseStatusException(HttpStatus.CONFLICT);
        if("APPROVED".equals(d.state()))return d;
        jdbc.update("INSERT INTO approvals(id,workspace_id,draft_id,revision,content_hash,actor_id) VALUES(?,?,?,?,?,?)",UUID.randomUUID(),p.workspaceId(),id,d.revision(),d.contentHash(),p.userId());
        jdbc.update("UPDATE drafts SET state='APPROVED' WHERE workspace_id=? AND id=?",p.workspaceId(),id);
        return read(p,id);
    }
    @Transactional
    public Attempt send(WorkspacePrincipal p,UUID id,Integer revision,String hash,String key){
        op(p);demo(p);if(key==null||!key.matches("[A-Za-z0-9_-]{16,128}"))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Idempotency-Key required");
        lock(p);var d=read(p,id);verifyRevision(d,revision,hash);
        String requestHash=TemplateRenderer.hash(id.toString(),Integer.toString(d.revision()),d.contentHash());
        var existing=jdbc.query("SELECT * FROM send_attempts WHERE workspace_id=? AND idempotency_key=? AND request_hash=?",OutreachService::attempt,p.workspaceId(),key,requestHash);
        if(!existing.isEmpty())return existing.getFirst();
        if(Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM send_attempts WHERE workspace_id=? AND (idempotency_key=? OR (candidate_id=? AND job_id=? AND contact_id=? AND kind=?)))",Boolean.class,p.workspaceId(),key,d.candidateId(),d.jobId(),d.contactId(),d.kind())))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Duplicate attempt");
        if(!"APPROVED".equals(d.state()))throw new ResponseStatusException(HttpStatus.CONFLICT,"Exact revision approval required");
        current(p,d);
        UUID approval=one(jdbc.queryForList("SELECT id FROM approvals WHERE workspace_id=? AND draft_id=? AND revision=? AND content_hash=? AND revoked_at IS NULL",UUID.class,p.workspaceId(),id,d.revision(),d.contentHash()));
        UUID attempt=UUID.randomUUID();
        // Atomic local outbox only: no network call, no actual delivery or fake provider message ID.
        jdbc.update("""
            INSERT INTO send_attempts(id,workspace_id,draft_id,revision,approval_id,job_id,contact_id,candidate_id,mode,state,idempotency_key,request_hash,finished_at,kind)
            VALUES(?,?,?,?,?,?,?,?,'DEMO','SIMULATED',?,?,CURRENT_TIMESTAMP,?)
            """,attempt,p.workspaceId(),id,d.revision(),approval,d.jobId(),d.contactId(),d.candidateId(),key,requestHash,d.kind());
        jdbc.update("UPDATE drafts SET state='SUBMITTED' WHERE workspace_id=? AND id=?",p.workspaceId(),id);
        return readAttempt(p,attempt);
    }
    @Transactional(readOnly=true)
    public Attempt readAttempt(WorkspacePrincipal p,UUID id){return one(jdbc.query("SELECT * FROM send_attempts WHERE workspace_id=? AND id=?",OutreachService::attempt,p.workspaceId(),id));}
    @Transactional(readOnly=true)
    public Page<Attempt> attempts(WorkspacePrincipal p,String cursor,int limit){
        if(limit<1||limit>100)throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        UUID after=null;if(cursor!=null){try{after=UUID.fromString(cursor);}catch(IllegalArgumentException ex){throw new ResponseStatusException(HttpStatus.BAD_REQUEST);}}
        List<Attempt> rows=after==null?jdbc.query("SELECT * FROM send_attempts WHERE workspace_id=? ORDER BY id LIMIT ?",OutreachService::attempt,p.workspaceId(),limit+1):
            jdbc.query("SELECT * FROM send_attempts WHERE workspace_id=? AND id>? ORDER BY id LIMIT ?",OutreachService::attempt,p.workspaceId(),after,limit+1);
        String next=null;if(rows.size()>limit){rows=new ArrayList<>(rows.subList(0,limit));next=rows.getLast().id().toString();}
        return new Page<>(rows,next);
    }

    /** One conservative, explicitly approved synthetic follow-up after a one-hour demo delay.
     * No automated mailbox access or scheduler. Caller holds the workspace lock. */
    private void followupAllowed(WorkspacePrincipal p,UUID root){
        var initial=readAttempt(p,root);
        if(!"INITIAL".equals(initial.kind())||!"SIMULATED".equals(initial.state())||initial.finishedAt()==null)
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"Initial simulation required");
        if(clock.instant().isBefore(initial.finishedAt().plus(Duration.ofHours(1))))
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"Demo follow-up is not due");
        if(Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM conversation_events WHERE workspace_id=? AND root_attempt_id=?)",Boolean.class,p.workspaceId(),root)))
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"Conversation already has a response");
    }
    @Transactional
    public Draft createFollowup(WorkspacePrincipal p,UUID originalDraft){
        op(p);demo(p);lock(p);
        var original=read(p,originalDraft);
        if(!"INITIAL".equals(original.kind())||!"SUBMITTED".equals(original.state()))
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"Initial submission required");
        UUID root=one(jdbc.queryForList("SELECT id FROM send_attempts WHERE workspace_id=? AND draft_id=? AND kind='INITIAL' AND state='SIMULATED'",UUID.class,p.workspaceId(),originalDraft));
        followupAllowed(p,root);
        var e=evidence(p,original.jobId(),original.contactId(),original.candidateId());
        var previous=jdbc.queryForList("SELECT id FROM drafts WHERE workspace_id=? AND parent_attempt_id=?",UUID.class,p.workspaceId(),root);
        if(!previous.isEmpty())return read(p,previous.getFirst());
        UUID id=UUID.randomUUID();
        jdbc.update("INSERT INTO drafts(id,workspace_id,job_id,contact_id,candidate_id,state,revision,created_by,kind,parent_attempt_id) VALUES(?,?,?,?,?,'DRAFT',1,?,'FOLLOW_UP',?)",id,p.workspaceId(),original.jobId(),original.contactId(),original.candidateId(),p.userId(),root);
        String subject="Follow-up: "+original.subject();
        if(subject.length()>250)subject=subject.substring(0,250);
        String body="Hello "+e.contactName()+",\n\nThis is a synthetic assessment follow-up about "+e.jobTitle()+".\nCandidate: "+e.candidate().name()+".\nSource: "+e.sourceUrl()+"\nNo real application or external transmission.";
        revision(p,id,1,original.templateId(),e,subject,body);
        return read(p,id);
    }
    public record DraftSummary(UUID id,String recipient,String subject,String candidateName,int revision,String state,String kind,Instant createdAt){}
    @Transactional(readOnly=true)
    public Page<DraftSummary> drafts(WorkspacePrincipal p,String cursor,int limit){
        if(limit<1||limit>100)throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        UUID after=null;
        if(cursor!=null){try{after=UUID.fromString(cursor);}catch(IllegalArgumentException ex){throw new ResponseStatusException(HttpStatus.BAD_REQUEST);}}
        String sql="""
            SELECT d.id,d.revision,d.state,d.kind,d.created_at,r.recipient,r.subject,r.candidate_name
            FROM drafts d JOIN draft_revisions r ON r.workspace_id=d.workspace_id AND r.draft_id=d.id AND r.revision=d.revision
            WHERE d.workspace_id=?
            """;
        org.springframework.jdbc.core.RowMapper<DraftSummary> mapper=(r,n)->new DraftSummary(id(r,"id"),r.getString("recipient"),r.getString("subject"),r.getString("candidate_name"),r.getInt("revision"),r.getString("state"),r.getString("kind"),instant(r,"created_at"));
        List<DraftSummary> rows=after==null?jdbc.query(sql+" ORDER BY d.id LIMIT ?",mapper,p.workspaceId(),limit+1):
            jdbc.query(sql+" AND d.id>? ORDER BY d.id LIMIT ?",mapper,p.workspaceId(),after,limit+1);
        String next=null;if(rows.size()>limit){rows=new ArrayList<>(rows.subList(0,limit));next=rows.getLast().id().toString();}
        return new Page<>(rows,next);
    }
}
