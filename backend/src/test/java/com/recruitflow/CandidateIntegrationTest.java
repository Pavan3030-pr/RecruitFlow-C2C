package com.recruitflow;

import com.recruitflow.candidates.CandidateService;
import com.recruitflow.identity.*;
import com.recruitflow.contacts.ContactService;
import com.recruitflow.discovery.DiscoveryService;
import com.recruitflow.outreach.OutreachService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(properties={"app.auth.demo-enabled=true","app.auth.mode=DEMO","app.auth.linkedin-enabled=false"})
class CandidateIntegrationTest {
    @Autowired CandidateService candidates;
    @Autowired IdentityService identity;
    @Autowired DiscoveryService discovery;
    @Autowired ContactService contacts;
    @Autowired OutreachService outreach;
    @Autowired JdbcTemplate jdbc;
    void status(int code,org.assertj.core.api.ThrowableAssert.ThrowingCallable call){assertThatThrownBy(call).isInstanceOfSatisfying(ResponseStatusException.class,e->assertThat(e.getStatusCode().value()).isEqualTo(code));}
    @Test void lifecycleVersionPaginationIsolationAndConsentHistory(){
        var p=identity.createDemo();var other=identity.createDemo();
        assertThat(candidates.list(p,null,25,null).items()).hasSize(1);
        status(400,()->candidates.create(p,"Synthetic applicant","Java",false));
        status(400,()->candidates.create(p,"","Java",true));
        var c=candidates.create(p,"Synthetic applicant","Java and Spring Boot",true);
        assertThat(c.consentState()).isEqualTo("REVOKED");
        assertThat(candidates.history(p,c.id())).extracting(CandidateService.ConsentEvent::event).containsExactly("CREATED");
        status(404,()->candidates.read(other,c.id()));
        status(404,()->candidates.history(other,c.id()));
        var granted=candidates.consent(p,c.id(),c.version(),"GRANTED","Simulated consent");
        assertThat(granted.version()).isEqualTo(1);
        assertThat(candidates.consent(p,c.id(),granted.version(),"GRANTED","Repeat").version()).isEqualTo(1);
        status(409,()->candidates.edit(p,c.id(),c.version(),"Old","Old"));
        var edited=candidates.edit(p,c.id(),granted.version(),"Synthetic revised","Java and SQL");
        assertThat(edited.version()).isEqualTo(2);
        var revoked=candidates.consent(p,c.id(),edited.version(),"REVOKED","Synthetic opt out");
        assertThat(revoked.version()).isEqualTo(3);
        assertThat(candidates.history(p,c.id())).extracting(CandidateService.ConsentEvent::event).containsExactlyInAnyOrder("CREATED","GRANTED","REVOKED");
        var page=candidates.list(p,null,1,null);assertThat(page.items()).hasSize(1);assertThat(page.nextCursor()).isNotNull();
        assertThat(candidates.list(p,page.nextCursor(),1,null).items().getFirst().id()).isNotEqualTo(page.items().getFirst().id());
        status(400,()->candidates.list(p,page.nextCursor(),1,"GRANTED"));
        var reviewer=new WorkspacePrincipal(p.userId(),p.workspaceId(),p.displayName(),"REVIEWER",p.workspaceMode());
        status(403,()->candidates.create(reviewer,"Synthetic","Summary",true));
        candidates.delete(p,c.id(),revoked.version());
        status(404,()->candidates.read(p,c.id()));
        assertThat(candidates.list(p,null,25,null).items()).hasSize(1);
        assertThat(jdbc.queryForObject("SELECT display_name FROM candidates WHERE workspace_id=? AND id=?",String.class,p.workspaceId(),c.id())).isEqualTo("Deleted candidate");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM candidate_consent_events WHERE workspace_id=? AND candidate_id=? AND event='DELETED'",Integer.class,p.workspaceId(),c.id())).isEqualTo(1);
    }
    @Test void candidateChangesRevokePendingApprovalAndDeletionBlocksOutreach(){
        var p=identity.createDemo();discovery.discover(p,"DEMO","Java Developer",50);
        var contact=contacts.list(p,null,null,null,100).items().stream().filter(c->c.effectiveState().equals("PENDING")).findFirst().orElseThrow();
        contacts.review(p,contact.jobId(),contact.contactId(),"APPROVED",contact.version(),"Synthetic evidence");
        var candidate=candidates.list(p,null,25,null).items().getFirst();
        var d=outreach.create(p,contact.jobId(),contact.contactId(),candidate.id(),outreach.templates(p).getFirst().id());
        outreach.approve(p,d.id(),d.revision(),d.contentHash());
        var edited=candidates.edit(p,candidate.id(),candidate.version(),"Updated synthetic name","Updated synthetic skills");
        assertThat(outreach.read(p,d.id()).state()).isEqualTo("DRAFT");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM approvals WHERE workspace_id=? AND draft_id=? AND revoked_at IS NOT NULL",Integer.class,p.workspaceId(),d.id())).isEqualTo(1);
        status(409,()->outreach.approve(p,d.id(),d.revision(),d.contentHash()));
        var next=outreach.edit(p,d.id(),d.revision(),d.contentHash(),"Synthetic subject","Updated synthetic skills");
        outreach.approve(p,next.id(),next.revision(),next.contentHash());
        var revoked=candidates.consent(p,candidate.id(),edited.version(),"REVOKED","Consent withdrawal");
        assertThat(outreach.read(p,d.id()).state()).isEqualTo("DRAFT");
        status(409,()->outreach.send(p,next.id(),next.revision(),next.contentHash(),"candidate-block-0001"));
        candidates.delete(p,candidate.id(),revoked.version());
        status(404,()->outreach.create(p,contact.jobId(),contact.contactId(),candidate.id(),outreach.templates(p).getFirst().id()));
        assertThat(outreach.attempts(p,null,25).items()).isEmpty();
    }
}
