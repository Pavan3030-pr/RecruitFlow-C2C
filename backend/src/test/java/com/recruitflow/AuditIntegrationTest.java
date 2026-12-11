package com.recruitflow;
import com.recruitflow.analytics.AuditService;
import com.recruitflow.identity.IdentityService;
import com.recruitflow.discovery.DiscoveryService;
import com.recruitflow.candidates.CandidateService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.web.server.ResponseStatusException;
import static org.assertj.core.api.Assertions.*;
@SpringBootTest(properties={"app.auth.demo-enabled=true","app.auth.mode=DEMO","app.auth.linkedin-enabled=false"})
class AuditIntegrationTest {
    @Autowired AuditService audit;@Autowired IdentityService identity;@Autowired DiscoveryService discovery;@Autowired CandidateService candidates;
    @Test void scopedActivityPaginationAndNoFreeText(){
        var p=identity.createDemo();var other=identity.createDemo();
        discovery.discover(p,"DEMO","Java Developer",50);
        var c=candidates.create(p,"Synthetic private name","Synthetic private summary",true);
        candidates.consent(p,c.id(),c.version(),"GRANTED","Synthetic private reason");
        var first=audit.list(p,null,null,1);
        assertThat(first.items()).hasSize(1);assertThat(first.nextCursor()).isNotNull();
        var next=audit.list(p,null,first.nextCursor(),1);
        assertThat(next.items()).hasSize(1);
        assertThat(next.items().getFirst().id()).isNotEqualTo(first.items().getFirst().id());
        assertThatThrownBy(()->audit.list(p,"CONSENT",first.nextCursor(),1)).isInstanceOf(ResponseStatusException.class);
        assertThat(audit.list(p,"DISCOVERY",null,25).items()).hasSize(1);
        assertThat(audit.list(other,"DISCOVERY",null,25).items()).isEmpty();
        assertThat(audit.list(p,"CONSENT",null,25).items()).extracting(AuditService.Event::action).contains("CANDIDATE_CREATED","CANDIDATE_GRANTED");
        assertThat(audit.list(p,null,null,100).toString()).doesNotContain("Synthetic private");
    }
}
