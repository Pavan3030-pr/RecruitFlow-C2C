package com.recruitflow;

import com.recruitflow.discovery.DiscoveryService;
import com.recruitflow.discovery.JobSourcePort.SourcePost;
import com.recruitflow.discovery.JobSourcePort.ApplicationContact;
import com.recruitflow.identity.WorkspacePrincipal;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(properties={"app.auth.mode=DEMO","app.auth.demo-enabled=true"})
class ApprovedImportIntegrationTest {
    @Autowired DiscoveryService discovery;
    @Autowired JdbcTemplate jdbc;
    WorkspacePrincipal workspace(String mode,String role){
        UUID wid=UUID.randomUUID(),uid=UUID.randomUUID();
        jdbc.update("INSERT INTO workspaces(id,name,mode) VALUES(?,?,?)",wid,"Import test",mode);
        jdbc.update("INSERT INTO users(id,issuer,subject,display_name) VALUES(?,?,?,?)",uid,"urn:recruitflow:test",uid.toString(),"Import tester");
        jdbc.update("INSERT INTO memberships(workspace_id,user_id,role) VALUES(?,?,?)",wid,uid,role);
        return new WorkspacePrincipal(uid,wid,"Import tester",role,mode);
    }
    @Test void authorizedOwnerImportUsesExistingPolicyAndNeverMixesWorkspaces(){
        var owner=workspace("AUTHORIZED_TEST","OWNER");
        var demo=workspace("DEMO","OPERATOR");
        var reviewer=workspace("AUTHORIZED_TEST","REVIEWER");
        var post=new SourcePost("test-import","https://jobs.example.org/post/1","Java Developer","Java developer C2C opportunity in Dallas, TX.",Instant.now().minusSeconds(60),"US","Dallas, TX","C2C",List.of(new ApplicationContact("Example application desk","desk@example.org","Application contact",true)));
        assertThatThrownBy(()->discovery.importApproved(demo,true,List.of(post))).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(()->discovery.importApproved(reviewer,true,List.of(post))).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(()->discovery.importApproved(owner,false,List.of(post))).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(()->discovery.importApproved(owner,true,List.of(post,post))).isInstanceOf(ResponseStatusException.class);
        var result=discovery.importApproved(owner,true,List.of(post));
        assertThat(result.status()).isEqualTo("COMPLETED");assertThat(result.counts().get("eligible")).isEqualTo(1);
        discovery.importApproved(owner,true,List.of(post));
        var jobs=discovery.list(owner,null,null,null,25).items();
        assertThat(jobs).hasSize(1);assertThat(jobs.getFirst().sourceMode()).isEqualTo("AUTHORIZED_TEST");
        assertThat(discovery.list(demo,null,null,null,25).items()).isEmpty();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM job_contacts WHERE workspace_id=?",Integer.class,owner.workspaceId())).isEqualTo(1);
    }
}
