package com.recruitflow.integrations;

import com.recruitflow.identity.WorkspacePrincipal;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;

@Service
@ConditionalOnProperty(name="app.gmail-test.enabled",havingValue="true")
public class GmailTestService {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final GmailTestTransport transport;
    public GmailTestService(JdbcTemplate jdbc,PlatformTransactionManager manager,GmailTestTransport transport){this.jdbc=jdbc;this.tx=new TransactionTemplate(manager);this.transport=transport;}
    public record View(String recipient,String state,boolean replyObserved,String followupState,boolean optedOut,boolean followupDue){}
    private record Attempt(UUID id,String state,String message,String thread,boolean reply,String followupState,boolean optedOut,boolean due){}
    private void authorize(WorkspacePrincipal p){
        if(!"AUTHORIZED_TEST".equals(p.workspaceMode())||!"OWNER".equals(p.role())||!transport.workspaceId.equals(p.workspaceId()))throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }
    private Attempt read(WorkspacePrincipal p){
        var rows=jdbc.query("SELECT id,state,provider_message_id,provider_thread_id,reply_observed,followup_state,opted_out,(created_at<=CURRENT_TIMESTAMP-INTERVAL '7 days') AS due FROM gmail_test_attempts WHERE workspace_id=?",(r,n)->new Attempt(r.getObject("id",UUID.class),r.getString("state"),r.getString("provider_message_id"),r.getString("provider_thread_id"),r.getBoolean("reply_observed"),r.getString("followup_state"),r.getBoolean("opted_out"),r.getBoolean("due")),p.workspaceId());
        return rows.isEmpty()?null:rows.getFirst();
    }
    public View view(WorkspacePrincipal p){authorize(p);var a=read(p);return new View(transport.recipient(),a==null?"READY":a.state(),a!=null&&a.reply(),a==null?null:a.followupState(),a!=null&&a.optedOut(),a!=null&&a.due()&&!a.reply()&&!a.optedOut()&&a.followupState()==null&&"PROVIDER_ACCEPTED".equals(a.state()));}
    public View send(WorkspacePrincipal p,String confirmedRecipient,String confirmation){
        authorize(p);
        if(!transport.recipient().equals(confirmedRecipient)||!"SEND TEST".equals(confirmation))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Exact test approval required");
        UUID claim=UUID.randomUUID();
        Boolean inserted=tx.execute(status->{
            jdbc.queryForObject("SELECT id FROM workspaces WHERE id=? FOR UPDATE",UUID.class,p.workspaceId());
            if(!Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM memberships WHERE workspace_id=? AND user_id=? AND role='OWNER')",Boolean.class,p.workspaceId(),p.userId())))throw new ResponseStatusException(HttpStatus.FORBIDDEN);
            return jdbc.update("INSERT INTO gmail_test_attempts(workspace_id,id,actor_id,state) VALUES(?,?,?,'CLAIMED') ON CONFLICT(workspace_id) DO NOTHING",p.workspaceId(),claim,p.userId())==1;
        });
        if(!Boolean.TRUE.equals(inserted))return view(p);
        // Commit claim before making the only external request. No retry after uncertain delivery.
        try{
            var accepted=transport.send(claim);
            jdbc.update("UPDATE gmail_test_attempts SET state='PROVIDER_ACCEPTED',provider_message_id=?,provider_thread_id=? WHERE workspace_id=? AND id=? AND state='CLAIMED'",accepted.messageId(),accepted.threadId(),p.workspaceId(),claim);
        }catch(RuntimeException ex){
            jdbc.update("UPDATE gmail_test_attempts SET state='UNKNOWN' WHERE workspace_id=? AND id=? AND state='CLAIMED'",p.workspaceId(),claim);
        }
        return view(p);
    }
    public View optOut(WorkspacePrincipal p){
        authorize(p);
        jdbc.update("UPDATE gmail_test_attempts SET opted_out=true WHERE workspace_id=?",p.workspaceId());
        return view(p);
    }
    public View followup(WorkspacePrincipal p,String confirmedRecipient,String confirmation){
        authorize(p);
        if(!transport.recipient().equals(confirmedRecipient)||!"SEND FOLLOWUP TEST".equals(confirmation))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Exact follow-up approval required");
        var a=read(p);
        if(a==null||!"PROVIDER_ACCEPTED".equals(a.state())||!a.due()||a.reply()||a.optedOut()||a.followupState()!=null)throw new ResponseStatusException(HttpStatus.CONFLICT,"Follow-up not eligible");
        // Fresh scoped reply check is required; failure means no send.
        sync(p);
        Boolean claimed=tx.execute(status->jdbc.update("UPDATE gmail_test_attempts SET followup_state='CLAIMED' WHERE workspace_id=? AND id=? AND state='PROVIDER_ACCEPTED' AND NOT reply_observed AND NOT opted_out AND followup_state IS NULL AND created_at<=CURRENT_TIMESTAMP-INTERVAL '7 days'",p.workspaceId(),a.id())==1);
        if(!Boolean.TRUE.equals(claimed))return view(p);
        try{
            var current=read(p);
            if(current.optedOut()||current.reply())throw new IllegalStateException("Suppressed");
            var sent=transport.followup(a.thread(),a.message());
            jdbc.update("UPDATE gmail_test_attempts SET followup_state='PROVIDER_ACCEPTED',followup_message_id=? WHERE workspace_id=? AND id=? AND followup_state='CLAIMED'",sent.messageId(),p.workspaceId(),a.id());
        }catch(RuntimeException ex){jdbc.update("UPDATE gmail_test_attempts SET followup_state='UNKNOWN' WHERE workspace_id=? AND id=? AND followup_state='CLAIMED'",p.workspaceId(),a.id());}
        return view(p);
    }
    public View sync(WorkspacePrincipal p){
        authorize(p);var a=read(p);
        if(a==null||!"PROVIDER_ACCEPTED".equals(a.state()))throw new ResponseStatusException(HttpStatus.CONFLICT,"Accepted test message required");
        try{
            boolean reply=transport.checkReply(a.thread(),a.message());
            jdbc.update("UPDATE gmail_test_attempts SET reply_observed=reply_observed OR ?,checked_at=CURRENT_TIMESTAMP WHERE workspace_id=? AND id=?",reply,p.workspaceId(),a.id());
        }catch(RuntimeException ex){throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Reply lookup not confirmed");}
        return view(p);
    }
}
