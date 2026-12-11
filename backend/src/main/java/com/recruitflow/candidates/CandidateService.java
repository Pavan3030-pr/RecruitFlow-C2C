package com.recruitflow.candidates;

import com.recruitflow.identity.WorkspacePrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.sql.*;
import java.time.*;
import java.util.*;

@Service
public class CandidateService {
    private final JdbcTemplate jdbc;
    public CandidateService(JdbcTemplate jdbc){this.jdbc=jdbc;}
    public record Candidate(UUID id,String name,String summary,String consentState,boolean synthetic,long version,Instant createdAt,Instant updatedAt){}
    public record Page(List<Candidate> items,String nextCursor){}
    public record ConsentEvent(UUID id,String event,String reason,long candidateVersion,Instant occurredAt){}
    private static UUID id(ResultSet r,String key)throws SQLException{return r.getObject(key,UUID.class);}
    private static Instant instant(ResultSet r,String key)throws SQLException{return r.getObject(key,OffsetDateTime.class).toInstant();}
    private static Candidate map(ResultSet r,int n)throws SQLException{return new Candidate(id(r,"id"),r.getString("display_name"),r.getString("profile_summary"),r.getString("consent_state"),r.getBoolean("synthetic"),r.getLong("version"),instant(r,"created_at"),instant(r,"updated_at"));}
    private static String text(String value,int max,boolean multiline){
        if(value==null||value.isBlank()||value.length()>max||value.chars().anyMatch(c->Character.isISOControl(c)&&!(multiline&&(c==10||c==13||c==9))))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid candidate field");
        return value.trim();
    }
    private void operator(WorkspacePrincipal p){
        if(!Set.of("OWNER","OPERATOR").contains(p.role()))throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        if(!"DEMO".equals(p.workspaceMode())&&!("AUTHORIZED_TEST".equals(p.workspaceMode())&&"OWNER".equals(p.role())))throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Synthetic candidate access requires owner");
    }
    private void lock(WorkspacePrincipal p){
        jdbc.queryForObject("SELECT id FROM workspaces WHERE id=? FOR UPDATE",UUID.class,p.workspaceId());
        var roles=jdbc.queryForList("SELECT role FROM memberships WHERE workspace_id=? AND user_id=?",String.class,p.workspaceId(),p.userId());
        if(roles.size()!=1||!roles.getFirst().equals(p.role()))throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }
    private void checkVersion(Candidate c,Long expected){
        if(expected==null||expected<0)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Version required");
        if(c.version()!=expected)throw new ResponseStatusException(HttpStatus.CONFLICT,"Candidate has changed");
    }
    private void event(WorkspacePrincipal p,UUID id,String event,String reason,long version){
        jdbc.update("INSERT INTO candidate_consent_events(id,workspace_id,candidate_id,actor_id,event,reason,candidate_version) VALUES(?,?,?,?,?,?,?)",UUID.randomUUID(),p.workspaceId(),id,p.userId(),event,reason,version);
    }
    private void invalidate(WorkspacePrincipal p,UUID id){
        jdbc.update("""
            UPDATE approvals SET revoked_at=CURRENT_TIMESTAMP WHERE workspace_id=? AND revoked_at IS NULL AND draft_id IN
            (SELECT id FROM drafts WHERE workspace_id=? AND candidate_id=? AND state='APPROVED')
            """,p.workspaceId(),p.workspaceId(),id);
        jdbc.update("UPDATE drafts SET state='DRAFT' WHERE workspace_id=? AND candidate_id=? AND state='APPROVED'",p.workspaceId(),id);
    }
    @Transactional(readOnly=true)
    public Candidate read(WorkspacePrincipal p,UUID candidate){
        var rows=jdbc.query("SELECT * FROM candidates WHERE workspace_id=? AND id=? AND deleted_at IS NULL",CandidateService::map,p.workspaceId(),candidate);
        if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND);return rows.getFirst();
    }
    @Transactional(readOnly=true)
    public Page list(WorkspacePrincipal p,String cursor,int limit,String consent){
        if(limit<1||limit>100||consent!=null&&!Set.of("GRANTED","REVOKED").contains(consent))throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        UUID after=null;String filter=Objects.toString(consent,"ALL");
        if(cursor!=null){try{
            if(cursor.length()>128)throw new IllegalArgumentException();
            String[] parts=new String(Base64.getUrlDecoder().decode(cursor),java.nio.charset.StandardCharsets.UTF_8).split(":",2);
            if(parts.length!=2||!parts[1].equals(filter))throw new IllegalArgumentException();after=UUID.fromString(parts[0]);
        }catch(IllegalArgumentException ex){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid cursor");}}
        StringBuilder sql=new StringBuilder("SELECT * FROM candidates WHERE workspace_id=? AND deleted_at IS NULL");
        List<Object> args=new ArrayList<>();args.add(p.workspaceId());
        if(consent!=null){sql.append(" AND consent_state=?");args.add(consent);}
        if(after!=null){sql.append(" AND id>?");args.add(after);}
        sql.append(" ORDER BY id LIMIT ?");args.add(limit+1);
        var rows=jdbc.query(sql.toString(),CandidateService::map,args.toArray());String next=null;
        if(rows.size()>limit){rows=new ArrayList<>(rows.subList(0,limit));next=Base64.getUrlEncoder().withoutPadding().encodeToString((rows.getLast().id()+":"+filter).getBytes(java.nio.charset.StandardCharsets.UTF_8));}
        return new Page(rows,next);
    }
    @Transactional
    public Candidate create(WorkspacePrincipal p,String name,String summary,Boolean syntheticAcknowledged){
        operator(p);if(!Boolean.TRUE.equals(syntheticAcknowledged))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Synthetic data acknowledgment required");
        String validName=text(name,160,false),validSummary=text(summary,2000,true);lock(p);
        UUID id=UUID.randomUUID();
        jdbc.update("INSERT INTO candidates(id,workspace_id,display_name,profile_summary,consent_state,synthetic,created_by) VALUES(?,?,?,?,'REVOKED',true,?)",id,p.workspaceId(),validName,validSummary,p.userId());
        event(p,id,"CREATED","Synthetic profile created; consent not yet granted",0);return read(p,id);
    }
    @Transactional
    public Candidate edit(WorkspacePrincipal p,UUID id,Long version,String name,String summary){
        operator(p);String validName=text(name,160,false),validSummary=text(summary,2000,true);lock(p);
        var c=read(p,id);checkVersion(c,version);
        if(c.name().equals(validName)&&c.summary().equals(validSummary))return c;
        jdbc.update("UPDATE candidates SET display_name=?,profile_summary=?,updated_at=CURRENT_TIMESTAMP,version=version+1 WHERE workspace_id=? AND id=?",validName,validSummary,p.workspaceId(),id);
        invalidate(p,id);return read(p,id);
    }
    @Transactional
    public Candidate consent(WorkspacePrincipal p,UUID id,Long version,String state,String reason){
        operator(p);if(state==null||!Set.of("GRANTED","REVOKED").contains(state))throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        String note=text(reason,250,false);lock(p);var c=read(p,id);checkVersion(c,version);
        if(c.consentState().equals(state))return c;
        jdbc.update("UPDATE candidates SET consent_state=?,updated_at=CURRENT_TIMESTAMP,version=version+1 WHERE workspace_id=? AND id=?",state,p.workspaceId(),id);
        event(p,id,state,note,c.version()+1);invalidate(p,id);return read(p,id);
    }
    @Transactional
    public void delete(WorkspacePrincipal p,UUID id,Long version){
        operator(p);lock(p);var c=read(p,id);checkVersion(c,version);
        // Remove active profile and block future drafts, preserving immutable simulated history.
        jdbc.update("UPDATE candidates SET display_name='Deleted candidate',profile_summary='Deleted synthetic profile',consent_state='REVOKED',deleted_at=CURRENT_TIMESTAMP,updated_at=CURRENT_TIMESTAMP,version=version+1 WHERE workspace_id=? AND id=?",p.workspaceId(),id);
        jdbc.update("DELETE FROM resumes WHERE workspace_id=? AND candidate_id=?",p.workspaceId(),id);
        event(p,id,"DELETED","Synthetic profile removed; historical simulation retained",c.version()+1);invalidate(p,id);
    }
    @Transactional(readOnly=true)
    public List<ConsentEvent> history(WorkspacePrincipal p,UUID id){
        read(p,id);
        return jdbc.query("SELECT * FROM candidate_consent_events WHERE workspace_id=? AND candidate_id=? ORDER BY occurred_at DESC,id LIMIT 100",(r,n)->new ConsentEvent(id(r,"id"),r.getString("event"),r.getString("reason"),r.getLong("candidate_version"),instant(r,"occurred_at")),p.workspaceId(),id);
    }
}
