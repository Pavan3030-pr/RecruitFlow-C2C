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
    public record View(String recipient,String state,boolean replyObserved){}
    private record Attempt(UUID id,String state,String message,String thread,boolean reply){}
    private void authorize(WorkspacePrincipal p){
        if(!"AUTHORIZED_TEST".equals(p.workspaceMode())||!"OWNER".equals(p.role())||!transport.workspaceId.equals(p.workspaceId()))throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }
    private Attempt read(WorkspacePrincipal p){
        var rows=jdbc.query("SELECT id,state,provider_message_id,provider_thread_id,reply_observed FROM gmail_test_attempts WHERE workspace_id=?",(r,n)->new Attempt(r.getObject("id",UUID.class),r.getString("state"),r.getString("provider_message_id"),r.getString("provider_thread_id"),r.getBoolean("reply_observed")),p.workspaceId());
        return rows.isEmpty()?null:rows.getFirst();
    }
    public View view(WorkspacePrincipal p){authorize(p);var a=read(p);return new View(transport.recipient(),a==null?"READY":a.state(),a!=null&&a.reply());}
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
