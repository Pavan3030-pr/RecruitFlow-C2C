package com.recruitflow;

import com.recruitflow.contacts.ContactService;
import com.recruitflow.discovery.DiscoveryService;
import com.recruitflow.discovery.JobSourcePort.SourcePost;
import com.recruitflow.identity.IdentityService;
import com.recruitflow.identity.WorkspacePrincipal;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;
import java.time.*;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(properties={"app.auth.demo-enabled=true","app.auth.mode=DEMO","app.auth.linkedin-enabled=false"})
class ContactIntegrationTest {
    @Autowired IdentityService identity;
    @Autowired DiscoveryService discovery;
    @Autowired ContactService contacts;
    @Autowired JdbcTemplate jdbc;
    @Test void dedupReviewIsolationSuppressionAndRevocation(){
        var p=identity.createDemo();var other=identity.createDemo();
        discovery.discover(p,"DEMO","Java Developer",50);
        var all=contacts.list(p,null,null,null,100).items();
        var eligible=all.stream().filter(c->c.effectiveState().equals("PENDING")).toList();
        assertThat(eligible).hasSize(2);
        var a=eligible.get(0);var b=eligible.get(1);
        assertThat(a.contactId()).isEqualTo(b.contactId());
        assertThat(a.jobId()).isNotEqualTo(b.jobId());
        assertThat(a.email()).isEqualTo("recruiting@example.invalid");
        assertThat(contacts.list(other,null,null,null,100).items()).isEmpty();
        assertThatThrownBy(()->contacts.review(other,a.jobId(),a.contactId(),"APPROVED",a.version(),"Verified"))
            .isInstanceOfSatisfying(ResponseStatusException.class,e->assertThat(e.getStatusCode().value()).isEqualTo(404));
        var approved=contacts.review(p,a.jobId(),a.contactId(),"APPROVED",a.version(),"Verified source");
        assertThat(approved.effectiveState()).isEqualTo("APPROVED");
        assertThatThrownBy(()->contacts.review(p,a.jobId(),a.contactId(),"REJECTED",a.version(),"Stale"))
            .isInstanceOfSatisfying(ResponseStatusException.class,e->assertThat(e.getStatusCode().value()).isEqualTo(409));
        discovery.discover(p,"DEMO","Java Developer",50);
        var after=contacts.list(p,a.jobId(),null,null,25).items().getFirst();
        assertThat(after.reviewState()).isEqualTo("APPROVED");
        assertThat(after.version()).isEqualTo(approved.version());
        var reviewer=new WorkspacePrincipal(p.userId(),p.workspaceId(),p.displayName(),"REVIEWER",p.workspaceMode());
        assertThatThrownBy(()->contacts.suppress(reviewer,a.contactId(),"Opt out")).isInstanceOfSatisfying(ResponseStatusException.class,e->assertThat(e.getStatusCode().value()).isEqualTo(403));
        contacts.suppress(p,a.contactId(),"Synthetic opt out");
        contacts.suppress(p,a.contactId(),"Repeated request");
        assertThat(contacts.list(p,null,null,null,100).items().stream().filter(c->c.contactId().equals(a.contactId())).toList()).allMatch(c->c.effectiveState().equals("SUPPRESSED"));
        var blocked=contacts.list(p,a.jobId(),null,null,25).items().getFirst();
        assertThatThrownBy(()->contacts.review(p,a.jobId(),a.contactId(),"APPROVED",blocked.version(),"Attempt")).isInstanceOfSatisfying(ResponseStatusException.class,e->assertThat(e.getStatusCode().value()).isEqualTo(422));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM suppressions WHERE workspace_id=?",Integer.class,p.workspaceId())).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM contacts WHERE workspace_id=? AND email_key='recruiting@example.invalid'",Integer.class,p.workspaceId())).isEqualTo(1);
    }
    @Test void changedOrMissingEvidenceRevokesApprovalAndExpiredJobCannotApprove(){
        var p=identity.createDemo();discovery.discover(p,"DEMO","Java Developer",50);
        var a=contacts.list(p,null,null,null,100).items().stream().filter(c->c.effectiveState().equals("PENDING")).findFirst().orElseThrow();
        contacts.review(p,a.jobId(),a.contactId(),"APPROVED",a.version(),"Verified");
        var job=discovery.readJob(p,a.jobId());
        contacts.capture(p,a.jobId(),new SourcePost(job.externalId(),job.sourceUrl(),job.title(),job.description(),job.publishedAt(),job.country(),job.region(),job.contractEvidence()),Instant.now());
        var removed=contacts.list(p,a.jobId(),null,null,25).items().getFirst();
        assertThat(removed.active()).isFalse();assertThat(removed.effectiveState()).isEqualTo("BLOCKED");
        assertThat(removed.reviewState()).isEqualTo("PENDING");
        discovery.discover(p,"DEMO","Java Developer",50);
        var fresh=contacts.list(p,a.jobId(),null,null,25).items().getFirst();
        assertThat(fresh.effectiveState()).isEqualTo("PENDING");
        jdbc.update("UPDATE jobs SET published_at=CURRENT_TIMESTAMP-INTERVAL '25 hours' WHERE workspace_id=? AND id=?",p.workspaceId(),a.jobId());
        assertThatThrownBy(()->contacts.review(p,a.jobId(),a.contactId(),"APPROVED",fresh.version(),"Expired")).isInstanceOfSatisfying(ResponseStatusException.class,e->assertThat(e.getStatusCode().value()).isEqualTo(422));
    }
}
