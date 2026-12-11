package com.recruitflow.contacts;

import com.recruitflow.discovery.JobSourcePort.SourcePost;
import com.recruitflow.discovery.JobSourcePort.ApplicationContact;
import com.recruitflow.identity.WorkspacePrincipal;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.time.*;
import java.sql.*;
import java.util.*;

@Service
public class ContactService {
    private final JdbcTemplate jdbc;
    private final Clock clock;
    public ContactService(JdbcTemplate jdbc,Clock clock){this.jdbc=jdbc;this.clock=clock;}
    public record Contact(UUID associationId,UUID jobId,UUID contactId,String email,String name,String role,
        String sourceUrl,boolean permitted,boolean active,String reviewState,String effectiveState,
        boolean suppressed,long version,String reviewReason,String jobTitle,String sourceMode,String suppressionReason){}
    public record Page(List<Contact> items,String nextCursor){}
    private static OffsetDateTime utc(Instant t){return t.atOffset(ZoneOffset.UTC);}
    private static String safe(String s,int max){return s==null||s.isBlank()||s.length()>max||s.chars().anyMatch(Character::isISOControl)?null:s.trim();}
    private void operator(WorkspacePrincipal p){if(!Set.of("OWNER","OPERATOR").contains(p.role()))throw new ResponseStatusException(HttpStatus.FORBIDDEN);}
    private void lock(WorkspacePrincipal p){
        jdbc.queryForObject("SELECT id FROM workspaces WHERE id=? FOR UPDATE",UUID.class,p.workspaceId());
        var roles=jdbc.queryForList("SELECT role FROM memberships WHERE workspace_id=? AND user_id=?",String.class,p.workspaceId(),p.userId());
        if(roles.size()!=1||!roles.getFirst().equals(p.role()))throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }
    private boolean eligible(String decision,OffsetDateTime published,Instant now){
        return "ELIGIBLE".equals(decision)&&published!=null&&!published.toInstant().isAfter(now)&&!published.toInstant().isBefore(now.minus(Duration.ofHours(24)));
    }

    /** Only invoked from discovery with its workspace write lock and transaction. */
    @Transactional
    public void capture(WorkspacePrincipal p,UUID jobId,SourcePost post,Instant now){
        lock(p);
        if(!Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM jobs WHERE workspace_id=? AND id=?)",Boolean.class,p.workspaceId(),jobId)))throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        var supplied=post.applicationContacts()==null?List.<ApplicationContact>of():post.applicationContacts();
        Map<String,ApplicationContact> accepted=new LinkedHashMap<>();
        Set<String> conflicts=new HashSet<>();
        boolean invalid=supplied.size()>20,unpermitted=false;
        if(supplied.size()<=20)for(var c:supplied){
            if(c==null){invalid=true;continue;}
            var key=ContactEmail.canonical(c.email());
            String name=safe(c.name(),160),role=safe(c.role(),120);
            if(key.isEmpty()||name==null||role==null||post.sourceUrl()==null){invalid=true;continue;}
            String email=key.get();
            if(p.workspaceMode().equals("DEMO")&&!email.endsWith("@example.invalid")){invalid=true;continue;}
            if(!c.applicationUsePermitted()){unpermitted=true;conflicts.add(email);accepted.remove(email);continue;}
            if(conflicts.contains(email))continue;
            var canonical=new ApplicationContact(name,email,role,true);
            var previous=accepted.putIfAbsent(email,canonical);
            if(previous!=null&&!previous.equals(canonical)){conflicts.add(email);accepted.remove(email);invalid=true;}
        }
        List<UUID> seen=new ArrayList<>();
        for(var entry:accepted.entrySet()){
            var c=entry.getValue();
            UUID id=jdbc.queryForObject("""
                INSERT INTO contacts(id,workspace_id,email_key) VALUES(?,?,?)
                ON CONFLICT(workspace_id,email_key) DO UPDATE SET email_key=EXCLUDED.email_key RETURNING id
                """,UUID.class,UUID.randomUUID(),p.workspaceId(),entry.getKey());
            seen.add(id);
            jdbc.update("""
                INSERT INTO job_contacts(id,workspace_id,job_id,contact_id,display_name,contact_role,source_url,permitted,observed_at)
                VALUES(?,?,?,?,?,?,?,true,?)
                ON CONFLICT(workspace_id,job_id,contact_id) DO UPDATE SET
                  review_state=CASE WHEN job_contacts.active AND job_contacts.permitted AND job_contacts.display_name=EXCLUDED.display_name AND job_contacts.contact_role=EXCLUDED.contact_role AND job_contacts.source_url=EXCLUDED.source_url THEN job_contacts.review_state ELSE 'PENDING' END,
                  reviewed_by=CASE WHEN job_contacts.active AND job_contacts.permitted AND job_contacts.display_name=EXCLUDED.display_name AND job_contacts.contact_role=EXCLUDED.contact_role AND job_contacts.source_url=EXCLUDED.source_url THEN job_contacts.reviewed_by ELSE NULL END,
                  reviewed_at=CASE WHEN job_contacts.active AND job_contacts.permitted AND job_contacts.display_name=EXCLUDED.display_name AND job_contacts.contact_role=EXCLUDED.contact_role AND job_contacts.source_url=EXCLUDED.source_url THEN job_contacts.reviewed_at ELSE NULL END,
                  review_reason=CASE WHEN job_contacts.active AND job_contacts.permitted AND job_contacts.display_name=EXCLUDED.display_name AND job_contacts.contact_role=EXCLUDED.contact_role AND job_contacts.source_url=EXCLUDED.source_url THEN job_contacts.review_reason ELSE NULL END,
                  display_name=EXCLUDED.display_name,contact_role=EXCLUDED.contact_role,source_url=EXCLUDED.source_url,permitted=true,active=true,observed_at=EXCLUDED.observed_at,
                  version=CASE WHEN job_contacts.active AND job_contacts.permitted AND job_contacts.display_name=EXCLUDED.display_name AND job_contacts.contact_role=EXCLUDED.contact_role AND job_contacts.source_url=EXCLUDED.source_url THEN job_contacts.version ELSE job_contacts.version+1 END
                """,UUID.randomUUID(),p.workspaceId(),jobId,id,c.name(),c.role(),post.sourceUrl(),utc(now));
        }
        // Removed or conflicting source evidence invalidates old approval.
        var existing=jdbc.queryForList("SELECT contact_id FROM job_contacts WHERE workspace_id=? AND job_id=? AND active",UUID.class,p.workspaceId(),jobId);
        for(UUID id:existing)if(!seen.contains(id))jdbc.update("""
            UPDATE job_contacts SET active=false,permitted=false,review_state='PENDING',reviewed_by=NULL,reviewed_at=NULL,review_reason=NULL,version=version+1
            WHERE workspace_id=? AND job_id=? AND contact_id=?
            """,p.workspaceId(),jobId,id);
        String capture=!seen.isEmpty()?"PENDING":invalid?"INVALID":unpermitted?"UNPERMITTED":"MISSING";
        jdbc.update("UPDATE jobs SET contact_capture_state=? WHERE workspace_id=? AND id=?",capture,p.workspaceId(),jobId);
    }

    private static final String SELECT="""
        SELECT jc.*,c.email_key,j.title,j.source_mode,j.classification,j.published_at,
        (s.contact_id IS NOT NULL) AS suppressed,s.reason AS suppression_reason
        FROM job_contacts jc JOIN contacts c ON c.workspace_id=jc.workspace_id AND c.id=jc.contact_id
        JOIN jobs j ON j.workspace_id=jc.workspace_id AND j.id=jc.job_id
        LEFT JOIN suppressions s ON s.workspace_id=jc.workspace_id AND s.contact_id=jc.contact_id
        WHERE jc.workspace_id=?
        """;
    private Contact map(ResultSet rs,int i,Instant now)throws SQLException{
        boolean suppressed=rs.getBoolean("suppressed"),active=rs.getBoolean("active"),permitted=rs.getBoolean("permitted");
        String review=rs.getString("review_state");
        String effective=suppressed?"SUPPRESSED":!active||!permitted?"BLOCKED":
            !eligible(rs.getString("classification"),rs.getObject("published_at",OffsetDateTime.class),now)?"BLOCKED":review;
        return new Contact(rs.getObject("id",UUID.class),rs.getObject("job_id",UUID.class),rs.getObject("contact_id",UUID.class),
            rs.getString("email_key"),rs.getString("display_name"),rs.getString("contact_role"),rs.getString("source_url"),permitted,active,review,effective,
            suppressed,rs.getLong("version"),rs.getString("review_reason"),rs.getString("title"),rs.getString("source_mode"),rs.getString("suppression_reason"));
    }
    private Contact get(WorkspacePrincipal p,UUID jobId,UUID contactId,Instant now){
        var rows=jdbc.query(SELECT+" AND jc.job_id=? AND jc.contact_id=?",(rs,i)->map(rs,i,now),p.workspaceId(),jobId,contactId);
        if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND);return rows.getFirst();
    }
    @Transactional(readOnly=true)
    public Page list(WorkspacePrincipal p,UUID jobId,String reviewState,String cursor,int limit){
        return list(p,jobId,reviewState,null,null,cursor,limit);
    }
    @Transactional(readOnly=true)
    public Page list(WorkspacePrincipal p,UUID jobId,String reviewState,String effectiveState,String keyword,String cursor,int limit){
        if(limit<1||limit>100||reviewState!=null&&!Set.of("PENDING","APPROVED","REJECTED").contains(reviewState)
            ||effectiveState!=null&&!Set.of("PENDING","APPROVED","REJECTED","BLOCKED","SUPPRESSED").contains(effectiveState)
            ||keyword!=null&&(keyword.length()>120||keyword.chars().anyMatch(Character::isISOControl)))throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        String query=keyword==null?"":keyword.trim().toLowerCase(Locale.ROOT);
        String binding=com.recruitflow.outreach.TemplateRenderer.hash(Objects.toString(jobId,""),Objects.toString(reviewState,""),Objects.toString(effectiveState,""),query);
        UUID after=null;
        if(cursor!=null){try{
            if(cursor.length()>256)throw new IllegalArgumentException();
            String decoded=new String(Base64.getUrlDecoder().decode(cursor),java.nio.charset.StandardCharsets.UTF_8);
            String[] parts=decoded.split(":",2);
            if(parts.length!=2||!parts[1].equals(binding))throw new IllegalArgumentException();
            after=UUID.fromString(parts[0]);
        }catch(IllegalArgumentException ex){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid cursor");}}
        StringBuilder sql=new StringBuilder(SELECT);
        List<Object> args=new ArrayList<>();args.add(p.workspaceId());
        sql.append(" AND j.source_mode=?");args.add(p.workspaceMode());
        if(jobId!=null){sql.append(" AND jc.job_id=?");args.add(jobId);}
        if(reviewState!=null){sql.append(" AND jc.review_state=?");args.add(reviewState);}
        if(!query.isEmpty()){sql.append(" AND (strpos(lower(jc.display_name),?)>0 OR strpos(lower(c.email_key),?)>0 OR strpos(lower(j.title),?)>0)");args.add(query);args.add(query);args.add(query);}
        Instant now=clock.instant();
        if(effectiveState!=null){
            sql.append("""
                 AND (CASE WHEN s.contact_id IS NOT NULL THEN 'SUPPRESSED'
                    WHEN NOT jc.active OR NOT jc.permitted OR j.classification<>'ELIGIBLE'
                      OR j.published_at IS NULL OR j.published_at<? OR j.published_at>? THEN 'BLOCKED'
                    ELSE jc.review_state END)=?
                """);
            args.add(utc(now.minus(Duration.ofHours(24))));args.add(utc(now));args.add(effectiveState);
        }
        if(after!=null){sql.append(" AND jc.id>?");args.add(after);}
        sql.append(" ORDER BY jc.id LIMIT ?");args.add(limit+1);
        List<Contact> rows=jdbc.query(sql.toString(),(rs,i)->map(rs,i,now),args.toArray());
        String next=null;
        if(rows.size()>limit){rows=new ArrayList<>(rows.subList(0,limit));next=Base64.getUrlEncoder().withoutPadding().encodeToString((rows.getLast().associationId()+":"+binding).getBytes(java.nio.charset.StandardCharsets.UTF_8));}
        return new Page(rows,next);
    }
    @Transactional
    public Contact review(WorkspacePrincipal p,UUID jobId,UUID contactId,String state,Long version,String reason){
        operator(p);
        if(state==null||!Set.of("APPROVED","REJECTED").contains(state)||version==null||version<0||safe(reason,250)==null)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Decision, version and reason required");
        lock(p);Instant now=clock.instant();var current=get(p,jobId,contactId,now);
        if(current.version()!=version)throw new ResponseStatusException(HttpStatus.CONFLICT,"Contact evidence changed");
        if(state.equals("APPROVED")&&(!current.active()||!current.permitted()||current.suppressed()||current.effectiveState().equals("BLOCKED")))throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"Contact not eligible for approval");
        jdbc.update("""
            UPDATE job_contacts SET review_state=?,reviewed_by=?,reviewed_at=?,review_reason=?,version=version+1
            WHERE workspace_id=? AND job_id=? AND contact_id=?
            """,state,p.userId(),utc(now),reason.trim(),p.workspaceId(),jobId,contactId);
        return get(p,jobId,contactId,now);
    }
    @Transactional
    public void suppress(WorkspacePrincipal p,UUID contactId,String reason){
        operator(p);if(safe(reason,250)==null)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Suppression reason required");
        lock(p);
        if(!Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM contacts WHERE workspace_id=? AND id=?)",Boolean.class,p.workspaceId(),contactId)))throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        jdbc.update("INSERT INTO suppressions(workspace_id,contact_id,reason,actor_id) VALUES(?,?,?,?) ON CONFLICT DO NOTHING",p.workspaceId(),contactId,reason.trim(),p.userId());
        jdbc.update("UPDATE job_contacts SET review_state='PENDING',reviewed_by=NULL,reviewed_at=NULL,review_reason=NULL,version=version+1 WHERE workspace_id=? AND contact_id=? AND review_state='APPROVED'",p.workspaceId(),contactId);
    }
}
