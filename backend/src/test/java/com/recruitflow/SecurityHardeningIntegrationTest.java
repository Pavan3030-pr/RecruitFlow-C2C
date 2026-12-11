package com.recruitflow;
import com.recruitflow.identity.IdentityService;
import com.recruitflow.discovery.DiscoveryService;
import com.recruitflow.contacts.ContactService;
import com.recruitflow.outreach.OutreachService;
import com.recruitflow.analytics.AuditService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import java.net.*;
import java.net.http.*;
import java.io.ByteArrayInputStream;
import java.util.UUID;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={"app.auth.demo-enabled=true","app.auth.mode=DEMO","app.auth.linkedin-enabled=false","server.servlet.session.cookie.secure=false"})
class SecurityHardeningIntegrationTest {
    @LocalServerPort int port;
    @Autowired IdentityService identity;@Autowired JdbcTemplate jdbc;@Autowired DiscoveryService discovery;
    @Autowired ContactService contacts;@Autowired OutreachService outreach;@Autowired AuditService audit;
    @Test void guardRejectsCrossOriginAndOversizedChunkedBodies()throws Exception{
        try(var client=HttpClient.newHttpClient()){
            String url="http://localhost:"+port+"/api/v1/auth/demo";
            var cross=client.send(HttpRequest.newBuilder(URI.create(url)).header("Origin","https://untrusted.example.invalid").POST(HttpRequest.BodyPublishers.noBody()).build(),HttpResponse.BodyHandlers.ofString());
            assertThat(cross.statusCode()).isEqualTo(403);
            byte[] oversized=new byte[256*1024+1];
            var large=client.send(HttpRequest.newBuilder(URI.create(url)).header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofInputStream(()->new ByteArrayInputStream(oversized))).build(),HttpResponse.BodyHandlers.ofString());
            assertThat(large.statusCode()).isEqualTo(413);
            var wrong=client.send(HttpRequest.newBuilder(URI.create(url)).header("Content-Type","text/plain").POST(HttpRequest.BodyPublishers.ofString("test")).build(),HttpResponse.BodyHandlers.ofString());
            assertThat(wrong.statusCode()).isEqualTo(415);
            var valid=client.send(HttpRequest.newBuilder(URI.create(url)).header("Origin","http://localhost:5173").POST(HttpRequest.BodyPublishers.noBody()).build(),HttpResponse.BodyHandlers.ofString());
            assertThat(valid.statusCode()).isEqualTo(403); // origin is not a substitute for CSRF
        }
    }
    @Test void transactionalAuditAndExpiredWorkspacePurge(){
        var p=identity.createDemo();var other=identity.createDemo();
        discovery.discover(p,"DEMO","Java Developer",50);
        var c=contacts.list(p,null,null,null,100).items().stream().filter(x->x.effectiveState().equals("PENDING")).findFirst().orElseThrow();
        contacts.review(p,c.jobId(),c.contactId(),"APPROVED",c.version(),"Synthetic private reason");
        var d=outreach.create(p,c.jobId(),c.contactId(),outreach.candidates(p).getFirst().id(),outreach.templates(p).getFirst().id());
        outreach.approve(p,d.id(),d.revision(),d.contentHash());
        var a=outreach.send(p,d.id(),d.revision(),d.contentHash(),"security-test-key-01");
        jdbc.update("UPDATE send_attempts SET finished_at=CURRENT_TIMESTAMP-INTERVAL '2 hours' WHERE id=?",a.id());
        var follow=outreach.createFollowup(p,d.id());
        outreach.approve(p,follow.id(),follow.revision(),follow.contentHash());
        outreach.send(p,follow.id(),follow.revision(),follow.contentHash(),"security-test-key-02");
        var records=audit.list(p,"SECURITY",null,100).items();
        assertThat(records).extracting(AuditService.Event::action).contains("DRAFT_REVISION_CREATED","DRAFT_APPROVED","LOCAL_ATTEMPT_SIMULATED","CONTACT_STATE_APPROVED");
        assertThat(records.toString()).doesNotContain("Synthetic private reason","@example.invalid");
        assertThat(audit.list(other,"SECURITY",null,100).items()).noneMatch(e->e.referenceId().equals(d.id()));
        jdbc.update("UPDATE workspaces SET created_at=CURRENT_TIMESTAMP-INTERVAL '31 days' WHERE id=?",p.workspaceId());
        assertThat(jdbc.queryForObject("SELECT purge_expired_demo_workspaces(100)",Integer.class)).isGreaterThanOrEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM workspaces WHERE id=?",Integer.class,p.workspaceId())).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM send_attempts WHERE workspace_id=?",Integer.class,p.workspaceId())).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM security_events WHERE workspace_id=?",Integer.class,p.workspaceId())).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM workspaces WHERE id=?",Integer.class,other.workspaceId())).isEqualTo(1);
    }
}
