package com.recruitflow.conversations;

import com.recruitflow.identity.WorkspacePrincipal;
import com.recruitflow.contacts.ContactService;
import com.recruitflow.outreach.OutreachService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.sql.*;
import java.time.*;
import java.util.*;

@Service
public class ConversationService {
    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final ContactService contacts;
    private final OutreachService outreach;
    public ConversationService(JdbcTemplate jdbc,Clock clock,ContactService contacts,OutreachService outreach){
        this.jdbc=jdbc;this.clock=clock;this.contacts=contacts;this.outreach=outreach;
    }
    public record Event(UUID id,UUID observedAttemptId,String type,Instant occurredAt){}
    public record Thread(UUID rootAttemptId,String state,Instant followupDueAt,boolean followupDraftExists,List<Event> events,boolean simulated){}
    private record Link(UUID root,UUID contact){}
    private static UUID id(ResultSet r,String k)throws SQLException{return r.getObject(k,UUID.class);}
    private static Instant time(ResultSet r,String k)throws SQLException{return r.getObject(k,OffsetDateTime.class).toInstant();}
    private static Event event(ResultSet r,int n)throws SQLException{return new Event(id(r,"id"),id(r,"observed_attempt_id"),r.getString("event_type"),time(r,"occurred_at"));}
    private void lock(WorkspacePrincipal p){
        jdbc.queryForObject("SELECT id FROM workspaces WHERE id=? FOR UPDATE",UUID.class,p.workspaceId());
        var roles=jdbc.queryForList("SELECT role FROM memberships WHERE workspace_id=? AND user_id=?",String.class,p.workspaceId(),p.userId());
        if(roles.size()!=1||!roles.getFirst().equals(p.role()))throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }
    private Link link(WorkspacePrincipal p,UUID attempt){
        var rows=jdbc.query("""
            SELECT coalesce(d.parent_attempt_id,a.id) AS root,a.contact_id
            FROM send_attempts a JOIN drafts d ON d.workspace_id=a.workspace_id AND d.id=a.draft_id
            WHERE a.workspace_id=? AND a.id=? AND a.mode='DEMO' AND a.state='SIMULATED'
            """,(r,n)->new Link(id(r,"root"),id(r,"contact_id")),p.workspaceId(),attempt);
        if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND);return rows.getFirst();
    }
    @Transactional(readOnly=true)
    public Thread read(WorkspacePrincipal p,UUID attempt){
        var l=link(p,attempt);
        var events=jdbc.query("SELECT * FROM conversation_events WHERE workspace_id=? AND root_attempt_id=? ORDER BY occurred_at,id LIMIT 100",ConversationService::event,p.workspaceId(),l.root());
        var initial=outreach.readAttempt(p,l.root());
        Instant due=initial.finishedAt().plus(Duration.ofHours(1));
        boolean exists=Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM drafts WHERE workspace_id=? AND parent_attempt_id=?)",Boolean.class,p.workspaceId(),l.root()));
        boolean submitted=Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM drafts WHERE workspace_id=? AND parent_attempt_id=? AND state='SUBMITTED')",Boolean.class,p.workspaceId(),l.root()));
        boolean suppressed=Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM suppressions WHERE workspace_id=? AND contact_id=?)",Boolean.class,p.workspaceId(),l.contact()));
        String state=suppressed?"SUPPRESSED":!events.isEmpty()?"REPLIED":submitted?"FOLLOW_UP_SIMULATED":exists?"FOLLOW_UP_DRAFT":clock.instant().isBefore(due)?"WAITING":"DUE_FOR_REVIEW";
        return new Thread(l.root(),state,due,exists,events,true);
    }
    @Transactional
    public Thread record(WorkspacePrincipal p,UUID attempt,String type,String key){
        if(!Set.of("OWNER","OPERATOR").contains(p.role())||!"DEMO".equals(p.workspaceMode()))throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        if(type==null||!Set.of("REPLIED","OPT_OUT").contains(type)||key==null||!key.matches("[A-Za-z0-9_-]{16,128}"))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Synthetic event type and idempotency key required");
        lock(p);var l=link(p,attempt);
        var previous=jdbc.query("SELECT * FROM conversation_events WHERE workspace_id=? AND event_key=?",ConversationService::event,p.workspaceId(),key);
        if(!previous.isEmpty()){
            var e=previous.getFirst();
            if(!e.observedAttemptId().equals(attempt)||!e.type().equals(type))throw new ResponseStatusException(HttpStatus.CONFLICT,"Event key already used");
            return read(p,attempt);
        }
        if(jdbc.queryForObject("SELECT count(*) FROM conversation_events WHERE workspace_id=? AND root_attempt_id=?",Integer.class,p.workspaceId(),l.root())>=100)
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"Synthetic event limit reached");
        jdbc.update("INSERT INTO conversation_events(id,workspace_id,root_attempt_id,observed_attempt_id,event_key,event_type,actor_id) VALUES(?,?,?,?,?,?,?)",UUID.randomUUID(),p.workspaceId(),l.root(),attempt,key,type,p.userId());
        if("OPT_OUT".equals(type))contacts.suppress(p,l.contact(),"Synthetic conversation opt-out");
        // Invalidate pending follow-up approval immediately; submitted history stays immutable.
        jdbc.update("""
            UPDATE approvals SET revoked_at=CURRENT_TIMESTAMP WHERE workspace_id=? AND revoked_at IS NULL AND draft_id IN
            (SELECT id FROM drafts WHERE workspace_id=? AND parent_attempt_id=? AND state='APPROVED')
            """,p.workspaceId(),p.workspaceId(),l.root());
        jdbc.update("UPDATE drafts SET state='DRAFT' WHERE workspace_id=? AND parent_attempt_id=? AND state='APPROVED'",p.workspaceId(),l.root());
        return read(p,attempt);
    }
}
