package com.recruitflow;
import com.recruitflow.identity.*;
import com.recruitflow.discovery.DiscoveryService;
import com.recruitflow.contacts.ContactService;
import com.recruitflow.outreach.OutreachService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(properties={"app.auth.demo-enabled=true","app.auth.mode=DEMO","app.auth.linkedin-enabled=false"})
class OutreachIntegrationTest {
    @Autowired IdentityService identity;
    @Autowired DiscoveryService discovery;
    @Autowired ContactService contacts;
    @Autowired OutreachService outreach;
    @Autowired JdbcTemplate jdbc;
    record Fixture(WorkspacePrincipal p,ContactService.Contact contact,UUID candidate,UUID template){}
    Fixture setup(){
        var p=identity.createDemo();discovery.discover(p,"DEMO","Java Developer",50);
        var c=contacts.list(p,null,null,null,100).items().stream().filter(x->x.effectiveState().equals("PENDING")).findFirst().orElseThrow();
        c=contacts.review(p,c.jobId(),c.contactId(),"APPROVED",c.version(),"Synthetic application evidence");
        return new Fixture(p,c,outreach.candidates(p).getFirst().id(),outreach.templates(p).getFirst().id());
    }
    OutreachService.Draft draft(Fixture f){return outreach.create(f.p(),f.contact().jobId(),f.contact().contactId(),f.candidate(),f.template());}
    void status(int code,org.assertj.core.api.ThrowableAssert.ThrowingCallable f){assertThatThrownBy(f).isInstanceOfSatisfying(ResponseStatusException.class,e->assertThat(e.getStatusCode().value()).isEqualTo(code));}
    @Test void immutableRevisionApprovalAndIdempotency(){
        var f=setup();var d=draft(f);var p=f.p();String key="unique-test-key-0001";
        assertThat(d.recipient()).endsWith("@example.invalid");assertThat(d.body()).contains("synthetic").doesNotContain("{{");
        status(409,()->outreach.send(p,d.id(),d.revision(),d.contentHash(),key));
        var approved=outreach.approve(p,d.id(),d.revision(),d.contentHash());
        var edited=outreach.edit(p,d.id(),approved.revision(),approved.contentHash(),"Updated subject","Synthetic edited assessment body");
        assertThat(edited.state()).isEqualTo("DRAFT");assertThat(edited.revision()).isEqualTo(2);assertThat(edited.contentHash()).isNotEqualTo(d.contentHash());
        status(409,()->outreach.send(p,d.id(),d.revision(),d.contentHash(),key));
        status(409,()->outreach.send(p,d.id(),edited.revision(),edited.contentHash(),key));
        outreach.approve(p,d.id(),edited.revision(),edited.contentHash());
        var sent=outreach.send(p,d.id(),edited.revision(),edited.contentHash(),key);
        assertThat(sent.state()).isEqualTo("SIMULATED");assertThat(sent.mode()).isEqualTo("DEMO");
        assertThat(outreach.send(p,d.id(),edited.revision(),edited.contentHash(),key).id()).isEqualTo(sent.id());
        status(409,()->outreach.send(p,d.id(),edited.revision(),edited.contentHash(),"different-key-0001"));
        var duplicate=draft(f);outreach.approve(p,duplicate.id(),duplicate.revision(),duplicate.contentHash());
        status(409,()->outreach.send(p,duplicate.id(),duplicate.revision(),duplicate.contentHash(),"different-key-0002"));
        var other=identity.createDemo();
        status(404,()->outreach.read(other,d.id()));status(404,()->outreach.readAttempt(other,sent.id()));
        assertThat(outreach.attempts(other,null,25).items()).isEmpty();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM draft_revisions WHERE workspace_id=? AND draft_id=?",Integer.class,p.workspaceId(),d.id())).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM approvals WHERE workspace_id=? AND draft_id=? AND revoked_at IS NOT NULL",Integer.class,p.workspaceId(),d.id())).isEqualTo(1);
    }
    @Test void suppressionConsentAndFreshnessBlockApprovedDrafts(){
        var f=setup();var p=f.p();var d=draft(f);outreach.approve(p,d.id(),d.revision(),d.contentHash());
        jdbc.update("UPDATE candidates SET consent_state='REVOKED',version=version+1 WHERE workspace_id=? AND id=?",p.workspaceId(),f.candidate());
        status(422,()->outreach.send(p,d.id(),d.revision(),d.contentHash(),"consent-test-key-01"));
        jdbc.update("UPDATE candidates SET consent_state='GRANTED',version=version+1 WHERE workspace_id=? AND id=?",p.workspaceId(),f.candidate());
        status(409,()->outreach.send(p,d.id(),d.revision(),d.contentHash(),"consent-test-key-02"));
        var revised=outreach.edit(p,d.id(),d.revision(),d.contentHash(),d.subject(),d.body());
        outreach.approve(p,d.id(),revised.revision(),revised.contentHash());
        contacts.suppress(p,f.contact().contactId(),"Opt out");
        status(422,()->outreach.send(p,d.id(),revised.revision(),revised.contentHash(),"suppress-test-key-01"));
        assertThat(outreach.attempts(p,null,25).items()).isEmpty();
    }
    @Test void concurrentDuplicateClaimsAreAtomic()throws Exception{
        var f=setup();var p=f.p();var d=draft(f);outreach.approve(p,d.id(),d.revision(),d.contentHash());
        try(var pool=Executors.newFixedThreadPool(4)){
            var calls=new ArrayList<Callable<UUID>>();
            for(int i=0;i<4;i++)calls.add(()->outreach.send(p,d.id(),d.revision(),d.contentHash(),"parallel-test-key-01").id());
            var ids=new HashSet<UUID>();for(var result:pool.invokeAll(calls))ids.add(result.get());
            assertThat(ids).hasSize(1);
        }
        assertThat(outreach.attempts(p,null,25).items()).hasSize(1);
    }

    @Test void batchPreparesDistinctCandidatesAndNeverSends(){
        var f=setup();var p=f.p();UUID second=UUID.randomUUID();
        jdbc.update("INSERT INTO candidates(id,workspace_id,display_name,profile_summary,consent_state,synthetic) VALUES(?,?,?,?,'GRANTED',true)",second,p.workspaceId(),"Second synthetic candidate","Java synthetic profile");
        var ids=List.of(f.candidate(),second);
        var drafts=outreach.prepareBatch(p,f.contact().jobId(),f.contact().contactId(),ids,f.template());
        assertThat(drafts).hasSize(2).allMatch(d->d.state().equals("DRAFT"));
        assertThat(outreach.prepareBatch(p,f.contact().jobId(),f.contact().contactId(),ids,f.template())).extracting(OutreachService.Draft::id).containsExactlyElementsOf(drafts.stream().map(OutreachService.Draft::id).toList());
        assertThat(outreach.attempts(p,null,25).items()).isEmpty();
        status(400,()->outreach.prepareBatch(p,f.contact().jobId(),f.contact().contactId(),List.of(second,second),f.template()));
        jdbc.update("UPDATE candidates SET consent_state='REVOKED' WHERE id=?",second);
        status(422,()->outreach.prepareBatch(p,f.contact().jobId(),f.contact().contactId(),ids,f.template()));
    }
    @Test void draftsListIsScopedAndPaginated(){
        var f=setup();var a=draft(f);var b=draft(f);
        var page=outreach.drafts(f.p(),null,1);
        assertThat(page.items()).hasSize(1);assertThat(page.nextCursor()).isNotNull();
        var next=outreach.drafts(f.p(),page.nextCursor(),1);
        assertThat(next.items()).hasSize(1);
        assertThat(java.util.List.of(page.items().getFirst().id(),next.items().getFirst().id())).containsExactlyInAnyOrder(a.id(),b.id());
        assertThat(outreach.drafts(identity.createDemo(),null,25).items()).isEmpty();
        status(400,()->outreach.drafts(f.p(),"invalid",25));
        outreach.approve(f.p(),a.id(),a.revision(),a.contentHash());
        assertThat(outreach.drafts(f.p(),null,25).items()).anyMatch(d->d.id().equals(a.id())&&d.state().equals("APPROVED"));
    }
}
