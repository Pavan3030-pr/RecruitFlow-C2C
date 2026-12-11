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
    public IdentityService(JdbcTemplate jdbc, AuthSettings settings) { this.jdbc = jdbc; this.settings = settings; }

    @Transactional
    public WorkspacePrincipal createDemo() {
        if (!settings.demoEnabled || !settings.mode.equals("DEMO")) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        UUID user = UUID.randomUUID(), workspace = UUID.randomUUID();
        jdbc.update("INSERT INTO workspaces(id,name,mode) VALUES (?, ?, 'DEMO')", workspace, "Assessment workspace");
        jdbc.update("INSERT INTO users(id,issuer,subject,display_name) VALUES (?, ?, ?, ?)", user, "urn:recruitflow:demo", user.toString(), "Demo operator");
        jdbc.update("INSERT INTO memberships(workspace_id,user_id,role) VALUES (?, ?, 'OPERATOR')", workspace, user);
        jdbc.queryForObject("SELECT seed_demo_outreach(?)", Boolean.class, workspace);
        return new WorkspacePrincipal(user, workspace, "Demo operator", "OPERATOR", "DEMO");
    }

    @Transactional(readOnly = true)
    public WorkspacePrincipal authorizedLinkedIn(String issuer, String subject) {
        if (!settings.linkedinEnabled || !"https://www.linkedin.com".equals(issuer) || subject == null || subject.isBlank())
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        List<WorkspacePrincipal> matches = jdbc.query("""
            SELECT u.id AS user_id,w.id AS workspace_id,u.display_name,m.role,w.mode
            FROM users u JOIN memberships m ON m.user_id=u.id JOIN workspaces w ON w.id=m.workspace_id
            WHERE u.issuer=? AND u.subject=? AND w.mode='AUTHORIZED_TEST'
            """, (rs, n) -> new WorkspacePrincipal(rs.getObject("user_id",UUID.class),rs.getObject("workspace_id",UUID.class),
                rs.getString("display_name"),rs.getString("role"),rs.getString("mode")), issuer,subject);
        if (matches.size()!=1) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return matches.getFirst();
    }

    @Transactional(readOnly = true)
    public WorkspacePrincipal requireCurrent(Authentication auth) {
        if (auth == null || !(auth.getPrincipal() instanceof WorkspacePrincipal p))
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        List<WorkspacePrincipal> matches = jdbc.query("""
            SELECT u.id AS user_id,w.id AS workspace_id,u.display_name,m.role,w.mode
            FROM memberships m JOIN users u ON u.id=m.user_id JOIN workspaces w ON w.id=m.workspace_id
            WHERE m.user_id=? AND m.workspace_id=? AND w.mode=?
              AND (w.mode<>'DEMO' OR w.created_at>CURRENT_TIMESTAMP-INTERVAL '30 days')
            """, (rs,n) -> new WorkspacePrincipal(rs.getObject("user_id",UUID.class),rs.getObject("workspace_id",UUID.class),
                rs.getString("display_name"),rs.getString("role"),rs.getString("mode")),p.userId(),p.workspaceId(),settings.mode);
        if (matches.size()!=1) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        return matches.getFirst();
    }
}
