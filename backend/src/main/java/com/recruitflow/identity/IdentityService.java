package com.recruitflow.identity;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import java.util.List;
import java.util.UUID;

@Service
public class IdentityService {
    private final JdbcTemplate jdbc;
    private final AuthSettings settings;
    @org.springframework.beans.factory.annotation.Value("${app.auth.owner-email:}") private String ownerEmail;
    public IdentityService(JdbcTemplate jdbc, AuthSettings settings) { this.jdbc = jdbc; this.settings = settings; }

    @Transactional
    public WorkspacePrincipal createDemo() {
        if (!settings.demoEnabled || !java.util.Set.of("DEMO","ASSESSMENT").contains(settings.mode)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        UUID user = UUID.randomUUID(), workspace = UUID.randomUUID();
        if(!Boolean.TRUE.equals(jdbc.queryForObject("SELECT provision_demo_workspace(?,?)",Boolean.class,workspace,user)))
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Demo workspace capacity reached");
        return new WorkspacePrincipal(user, workspace, "Demo operator", "OPERATOR", "DEMO");
    }

    private static final org.slf4j.Logger LOG=org.slf4j.LoggerFactory.getLogger(IdentityService.class);
    private static boolean linkedInIssuer(String issuer){return "https://www.linkedin.com".equals(issuer)||"https://www.linkedin.com/oauth".equals(issuer);}

    @Transactional(readOnly = true)
    public WorkspacePrincipal authorizedLinkedIn(String issuer, String subject) {
        if (!settings.linkedinEnabled || !linkedInIssuer(issuer) || subject == null || subject.isBlank())
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        List<WorkspacePrincipal> matches = jdbc.query("""
            SELECT u.id AS user_id,w.id AS workspace_id,u.display_name,m.role,w.mode
            FROM users u JOIN memberships m ON m.user_id=u.id JOIN workspaces w ON w.id=m.workspace_id
            WHERE u.issuer=? AND u.subject=? AND w.mode='AUTHORIZED_TEST'
            """, (rs, n) -> new WorkspacePrincipal(rs.getObject("user_id",UUID.class),rs.getObject("workspace_id",UUID.class),
                rs.getString("display_name"),rs.getString("role"),rs.getString("mode")), "https://www.linkedin.com",subject);
        if (matches.size()!=1) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return matches.getFirst();
    }

    /**
     * Only called after the framework validates the signed ID token, nonce and issuer.
     * Missing or false email verification fails closed. First matching account binds the
     * fixed owner workspace permanently to its provider subject.
     */
    @Transactional
    public WorkspacePrincipal assessmentLinkedIn(String issuer,String subject,String email,Boolean verified) {
        if(!"ASSESSMENT".equals(settings.mode))return authorizedLinkedIn(issuer,subject);
        if(!settings.linkedinEnabled||!linkedInIssuer(issuer)||subject==null||subject.isBlank()||subject.length()>255||
            !Boolean.TRUE.equals(verified)||ownerEmail==null||ownerEmail.isBlank()||
            email==null||!ownerEmail.strip().equalsIgnoreCase(email.strip()))
            {LOG.warn("Owner enrollment rejected: verified_email_present={} email_verified={} owner_email_configured={} email_match={}",email!=null,Boolean.TRUE.equals(verified),ownerEmail!=null&&!ownerEmail.isBlank(),email!=null&&ownerEmail!=null&&ownerEmail.strip().equalsIgnoreCase(email.strip()));throw new ResponseStatusException(HttpStatus.FORBIDDEN);}
        if(!Boolean.TRUE.equals(jdbc.queryForObject("SELECT claim_assessment_owner(?)",Boolean.class,subject)))
            {LOG.warn("Owner enrollment rejected: subject binding conflict");throw new ResponseStatusException(HttpStatus.FORBIDDEN);}
        var p=authorizedLinkedIn(issuer,subject);
        if(!p.workspaceId().equals(UUID.fromString("7cd78218-50a9-4794-965a-15cd507f2e44"))||!"OWNER".equals(p.role()))throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return p;
    }

    @Transactional(readOnly = true)
    public WorkspacePrincipal requireCurrent(Authentication auth) {
        if (auth == null || !(auth.getPrincipal() instanceof WorkspacePrincipal p))
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        List<WorkspacePrincipal> matches = jdbc.query("""
            SELECT u.id AS user_id,w.id AS workspace_id,u.display_name,m.role,w.mode
            FROM memberships m JOIN users u ON u.id=m.user_id JOIN workspaces w ON w.id=m.workspace_id
            WHERE m.user_id=? AND m.workspace_id=? AND (w.mode=? OR ?='ASSESSMENT')
              AND (w.mode<>'DEMO' OR w.created_at>CURRENT_TIMESTAMP-INTERVAL '30 days')
            """, (rs,n) -> new WorkspacePrincipal(rs.getObject("user_id",UUID.class),rs.getObject("workspace_id",UUID.class),
                rs.getString("display_name"),rs.getString("role"),rs.getString("mode")),p.userId(),p.workspaceId(),settings.mode,settings.mode);
        if (matches.size()!=1) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        return matches.getFirst();
    }
}
