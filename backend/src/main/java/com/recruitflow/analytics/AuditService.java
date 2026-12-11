package com.recruitflow.analytics;

import com.recruitflow.identity.WorkspacePrincipal;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.time.*;
import java.util.*;

@Service
public class AuditService {
    private final JdbcTemplate jdbc;
    public AuditService(JdbcTemplate jdbc){this.jdbc=jdbc;}
    public record Event(String id,String category,String action,UUID referenceId,Instant occurredAt){}
    public record Page(List<Event> items,String nextCursor){}
    private static final Set<String> CATEGORIES=Set.of("DISCOVERY","CONSENT","CONTACT","APPROVAL","OUTREACH","CONVERSATION","TEMPLATE","SECURITY");
    // Read-only activity projection from persisted records; no message content, email or free-form reason.
    private static final String SQL="""
        WITH events AS (
          SELECT 'run:'||id::text AS event_id,'DISCOVERY' AS category,'RUN_'||status AS action,id AS ref,created_at AS happened FROM discovery_runs WHERE workspace_id=? AND source=?
          UNION ALL SELECT 'consent:'||id::text,'CONSENT','CANDIDATE_'||event,candidate_id,occurred_at FROM candidate_consent_events WHERE workspace_id=?
          UNION ALL SELECT 'suppression:'||contact_id::text,'CONTACT','MAILBOX_SUPPRESSED',contact_id,created_at FROM suppressions WHERE workspace_id=?
          UNION ALL SELECT 'approval:'||id::text,'APPROVAL','REVISION_APPROVED',draft_id,created_at FROM approvals WHERE workspace_id=?
          UNION ALL SELECT 'revoked:'||id::text,'APPROVAL','APPROVAL_REVOKED',draft_id,revoked_at FROM approvals WHERE workspace_id=? AND revoked_at IS NOT NULL
          UNION ALL SELECT 'attempt:'||id::text,'OUTREACH',kind||'_'||state,id,created_at FROM send_attempts WHERE workspace_id=? AND mode=?
          UNION ALL SELECT 'conversation:'||id::text,'CONVERSATION',event_type,root_attempt_id,occurred_at FROM conversation_events WHERE workspace_id=?
          UNION ALL SELECT 'template:'||id::text,'TEMPLATE','TEMPLATE_REVISION_CREATED',id,created_at FROM templates WHERE workspace_id=?
          UNION ALL SELECT 'security:'||id::text,'SECURITY',action,reference_id,occurred_at FROM security_events WHERE workspace_id=?
        ) SELECT * FROM events WHERE true
        """;
    @Transactional(readOnly=true)
    public Page list(WorkspacePrincipal p,String category,String cursor,int limit){
        if(limit<1||limit>100||category!=null&&!CATEGORIES.contains(category))throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        String filter=Objects.toString(category,"ALL");String key=null;OffsetDateTime time=null;
        if(cursor!=null)try{
            if(cursor.length()>512)throw new IllegalArgumentException();
            var parts=new String(Base64.getUrlDecoder().decode(cursor),java.nio.charset.StandardCharsets.UTF_8).split("\\|",3);
            if(parts.length!=3||!parts[0].equals(filter)||parts[2].length()>100)throw new IllegalArgumentException();
            time=Instant.parse(parts[1]).atOffset(ZoneOffset.UTC);key=parts[2];
        }catch(RuntimeException ex){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid cursor");}
        UUID w=p.workspaceId();
        List<Object> args=new ArrayList<>(List.of(w,"DEMO".equals(p.workspaceMode())?"DEMO":"APPROVED",w,w,w,w,w,p.workspaceMode(),w,w,w));
        StringBuilder sql=new StringBuilder(SQL);
        if(category!=null){sql.append(" AND category=?");args.add(category);}
        if(key!=null){sql.append(" AND (happened,event_id)<(?,?)");args.add(time);args.add(key);}
        sql.append(" ORDER BY happened DESC,event_id DESC LIMIT ?");args.add(limit+1);
        List<Event> rows=jdbc.query(sql.toString(),(r,n)->new Event(r.getString("event_id"),r.getString("category"),r.getString("action"),r.getObject("ref",UUID.class),r.getObject("happened",OffsetDateTime.class).toInstant()),args.toArray());
        String next=null;if(rows.size()>limit){rows=new ArrayList<>(rows.subList(0,limit));var last=rows.getLast();next=Base64.getUrlEncoder().withoutPadding().encodeToString((filter+"|"+last.occurredAt()+"|"+last.id()).getBytes(java.nio.charset.StandardCharsets.UTF_8));}
        return new Page(rows,next);
    }
}
