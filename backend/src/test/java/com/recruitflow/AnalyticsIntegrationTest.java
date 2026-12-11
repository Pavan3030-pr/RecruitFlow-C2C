package com.recruitflow;

import com.recruitflow.analytics.AnalyticsService;
import com.recruitflow.identity.IdentityService;
import com.recruitflow.discovery.DiscoveryService;
import com.recruitflow.contacts.ContactService;
import com.recruitflow.outreach.OutreachService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(properties={"app.auth.demo-enabled=true","app.auth.mode=DEMO","app.auth.linkedin-enabled=false"})
class AnalyticsIntegrationTest {
    @Autowired IdentityService identity;
    @Autowired DiscoveryService discovery;
    @Autowired ContactService contacts;
    @Autowired OutreachService outreach;
    @Autowired AnalyticsService analytics;
    @Autowired JdbcTemplate jdbc;
    @Test void emptyIsolationAndConsistentCurrentAndHistoricalCounts(){
        var p=identity.createDemo();var other=identity.createDemo();
        var empty=analytics.summary(p);
        assertThat(empty.jobs().total()).isZero();assertThat(empty.messages().simulated()).isZero();
        assertThat(empty.recentRuns()).isEmpty();assertThat(empty.reviewQueue()).isEmpty();
        var run=discovery.discover(p,"DEMO","Java Developer",50);
        discovery.discover(p,"DEMO","Java Developer",50);
        var initial=analytics.summary(p);
        assertThat(initial.mode()).isEqualTo("DEMO");
        assertThat(initial.jobs().total()).isEqualTo(run.counts().get("processed").longValue());
        assertThat(initial.jobs().total()).isEqualTo(initial.jobs().eligible()+initial.jobs().review()+initial.jobs().rejected()+initial.jobs().pending());
        assertThat(initial.jobs().eligible()).isEqualTo(2);
        assertThat(initial.contacts().pending()).isEqualTo(2);
        assertThat(initial.reviewQueue()).hasSize(2);
        assertThat(initial.recentRuns()).hasSize(2);
        assertThat(initial.recentRuns()).allMatch(r->r.processed()==r.eligible()+r.review()+r.rejected()+r.pending());
        var c=contacts.list(p,null,null,null,100).items().stream().filter(x->x.effectiveState().equals("PENDING")).findFirst().orElseThrow();
        contacts.review(p,c.jobId(),c.contactId(),"APPROVED",c.version(),"Synthetic evidence");
        var d=outreach.create(p,c.jobId(),c.contactId(),outreach.candidates(p).getFirst().id(),outreach.templates(p).getFirst().id());
        outreach.approve(p,d.id(),d.revision(),d.contentHash());
        outreach.send(p,d.id(),d.revision(),d.contentHash(),"analytics-test-key-01");
        var sent=analytics.summary(p);
        assertThat(sent.contacts().approved()).isEqualTo(1);assertThat(sent.contacts().pending()).isEqualTo(1);
        assertThat(sent.messages().simulated()).isEqualTo(1);assertThat(sent.messages().initial()).isEqualTo(1);
        jdbc.update("UPDATE jobs SET published_at=CURRENT_TIMESTAMP-INTERVAL '25 hours' WHERE workspace_id=? AND classification='ELIGIBLE'",p.workspaceId());
        var stale=analytics.summary(p);
        assertThat(stale.jobs().eligible()).isZero();assertThat(stale.contacts().approved()).isZero();
        assertThat(stale.contacts().pending()).isZero();assertThat(stale.reviewQueue()).isEmpty();
        assertThat(stale.recentRuns()).allMatch(r->r.eligible()==2);
        contacts.suppress(p,c.contactId(),"Synthetic opt out");
        assertThat(analytics.summary(p).contacts().suppressed()).isEqualTo(2);
        assertThat(analytics.summary(other).jobs().total()).isZero();
        assertThat(analytics.summary(other).messages().simulated()).isZero();
    }
}
