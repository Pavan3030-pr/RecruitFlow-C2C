package com.recruitflow;
import com.recruitflow.identity.IdentityService;
import com.recruitflow.identity.WorkspacePrincipal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;
import static org.assertj.core.api.Assertions.*;
@SpringBootTest(properties={"app.auth.mode=ASSESSMENT","app.auth.demo-enabled=true","app.auth.linkedin-enabled=true","app.auth.linkedin-client-id=ci-client","app.auth.linkedin-client-secret=ci-secret","app.auth.owner-email=owner@example.org"})
class AssessmentOwnerIntegrationTest{
 @Autowired IdentityService identity;
 @Autowired JdbcTemplate jdbc;
 @Test void verifiedAllowlistAndPersistentSubjectBinding(){
  String issuer="https://www.linkedin.com";
  assertThatThrownBy(()->identity.assessmentLinkedIn(issuer,"intruder","intruder@example.org",true)).isInstanceOf(ResponseStatusException.class);
  assertThatThrownBy(()->identity.assessmentLinkedIn(issuer,"intruder","owner@example.org",false)).isInstanceOf(ResponseStatusException.class);
  assertThatThrownBy(()->identity.assessmentLinkedIn(issuer,"intruder","owner@example.org",null)).isInstanceOf(ResponseStatusException.class);
  var owner=identity.assessmentLinkedIn(issuer,"signed-owner-subject","owner@example.org",true);
  assertThat(owner.role()).isEqualTo("OWNER");assertThat(owner.workspaceMode()).isEqualTo("AUTHORIZED_TEST");
  assertThat(identity.assessmentLinkedIn(issuer,"signed-owner-subject","OWNER@example.org",true)).isEqualTo(owner);
  assertThatThrownBy(()->identity.assessmentLinkedIn(issuer,"different-subject","owner@example.org",true)).isInstanceOf(ResponseStatusException.class);
  var demo=identity.createDemo();
  assertThat(demo.workspaceMode()).isEqualTo("DEMO");assertThat(demo.workspaceId()).isNotEqualTo(owner.workspaceId());
  for(var p:List.of(owner,demo))assertThat(identity.requireCurrent(UsernamePasswordAuthenticationToken.authenticated(p,null,List.of()))).isEqualTo(p);
 }
}
