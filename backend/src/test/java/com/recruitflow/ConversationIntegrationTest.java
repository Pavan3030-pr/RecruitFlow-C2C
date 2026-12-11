package com.recruitflow;

import com.recruitflow.identity.*;
import com.recruitflow.discovery.DiscoveryService;
import com.recruitflow.contacts.ContactService;
import com.recruitflow.outreach.OutreachService;
import com.recruitflow.conversations.ConversationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;
import java.util.UUID;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(properties={"app.auth.demo-enabled=true","app.auth.mode=DEMO","app.auth.linkedin-enabled=false"})
class ConversationIntegrationTest {
    @Autowired IdentityService identity; @Autowired DiscoveryService discovery;
    @Autowired ContactService contacts; @Autowired OutreachService outreach;
    @Autowired ConversationService conversations; @Autowired JdbcTemplate jdbc;
    record Fixture(WorkspacePrincipal p,OutreachService.Draft draft,OutreachService.Attempt attempt){}
    Fixture setup(){
        var p=identity.createDemo();discovery.discover(p,"DEMO","Java Developer",50);
        var c=contacts.list(p,null,null,null,100).items().stream().filter(x->x.effectiveState().equals("PENDING")).findFirst().orElseThrow();
        contacts.review(p,c.jobId(),c.contactId(),"APPROVED",c.version(),"Synthetic evidence");
        var d=outreach.create(p,c.jobId(),c.contactId(),outreach.candidates(p).getFirst().id(),outreach.templates(p).getFirst().id());
        outreach.approve(p,d.id(),d.revision(),d.contentHash());
        return new Fixture(p,d,outreach.send(p,d.id(),d.revision(),d.contentHash(),"initial-test-key-01"));
    }
    void due(Fixture f){jdbc.update("UPDATE send_attempts SET finished_at=CURRENT_TIMESTAMP-INTERVAL '2 hours' WHERE workspace_id=? AND id=?",f.p().workspaceId(),f.attempt().id());}
    void status(int code,org.assertj.core.api.ThrowableAssert.ThrowingCallable c){assertThatThrownBy(c).isInstanceOfSatisfying(ResponseStatusException.class,e->assertThat(e.getStatusCode().value()).isEqualTo(code));}
    @Test void oneFollowupWithExplicitApprovalAndThreadCorrelation(){
        var f=setup();var p=f.p();
        assertThat(conversations.read(p,f.attempt().id()).state()).isEqualTo("WAITING");
        status(422,()->outreach.createFollowup(p,f.draft().id()));due(f);
        assertThat(conversations.read(p,f.attempt().id()).state()).isEqualTo("DUE_FOR_REVIEW");
        var follow=outreach.createFollowup(p,f.draft().id());
        assertThat(follow.kind()).isEqualTo("FOLLOW_UP");assertThat(follow.parentAttemptId()).isEqualTo(f.attempt().id());
        assertThat(outreach.createFollowup(p,f.draft().id()).id()).isEqualTo(follow.id());
        status(409,()->outreach.send(p,follow.id(),follow.revision(),follow.contentHash(),"followup-test-key-01"));
        outreach.approve(p,follow.id(),follow.revision(),follow.contentHash());
        var sent=outreach.send(p,follow.id(),follow.revision(),follow.contentHash(),"followup-test-key-01");
        assertThat(sent.kind()).isEqualTo("FOLLOW_UP");assertThat(sent.state()).isEqualTo("SIMULATED");
        assertThat(conversations.read(p,sent.id()).rootAttemptId()).isEqualTo(f.attempt().id());
        assertThat(conversations.read(p,sent.id()).state()).isEqualTo("FOLLOW_UP_SIMULATED");
        status(409,()->outreach.send(p,follow.id(),follow.revision(),follow.contentHash(),"followup-test-key-02"));
        status(422,()->outreach.createFollowup(p,follow.id()));
        assertThat(conversations.record(p,sent.id(),"REPLIED","reply-event-key-0001").state()).isEqualTo("REPLIED");
        assertThat(conversations.read(p,f.attempt().id()).events()).hasSize(1);
        assertThat(conversations.record(p,sent.id(),"REPLIED","reply-event-key-0001").events()).hasSize(1);
        status(409,()->conversations.record(p,sent.id(),"OPT_OUT","reply-event-key-0001"));
        var other=identity.createDemo();status(404,()->conversations.read(other,sent.id()));
    }
    @Test void replyRevokesPendingApprovalAndOptOutSuppressesContact(){
        var f=setup();var p=f.p();due(f);
        var follow=outreach.createFollowup(p,f.draft().id());
        outreach.approve(p,follow.id(),follow.revision(),follow.contentHash());
        conversations.record(p,f.attempt().id(),"REPLIED","reply-event-key-0002");
        assertThat(outreach.read(p,follow.id()).state()).isEqualTo("DRAFT");
        status(422,()->outreach.approve(p,follow.id(),follow.revision(),follow.contentHash()));
        status(409,()->outreach.send(p,follow.id(),follow.revision(),follow.contentHash(),"followup-test-key-03"));
        status(422,()->outreach.createFollowup(p,f.draft().id()));
        assertThat(conversations.record(p,f.attempt().id(),"OPT_OUT","optout-event-key-001").state()).isEqualTo("SUPPRESSED");
        assertThat(contacts.list(p,null,null,null,100).items().stream().filter(c->c.contactId().equals(f.draft().contactId())).toList()).allMatch(c->c.suppressed());
        assertThat(outreach.attempts(p,null,25).items()).hasSize(1);
    }
}
