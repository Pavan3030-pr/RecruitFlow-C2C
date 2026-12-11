package com.recruitflow.integrations;

import com.recruitflow.identity.AuthSettings;
import com.recruitflow.identity.WorkspacePrincipal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(properties={"app.auth.mode=DEMO","app.auth.demo-enabled=true"})
class GmailTestServiceIntegrationTest {
 @Autowired JdbcTemplate jdbc;
 @Autowired PlatformTransactionManager tx;
 WorkspacePrincipal owner(){
   UUID wid=UUID.randomUUID(),uid=UUID.randomUUID();
   jdbc.update("INSERT INTO workspaces(id,name,mode) VALUES(?,?,'AUTHORIZED_TEST')",wid,"Gmail test");
   jdbc.update("INSERT INTO users(id,issuer,subject,display_name) VALUES(?,?,?,?)",uid,"urn:recruitflow:test",uid.toString(),"Test owner");
   jdbc.update("INSERT INTO memberships(workspace_id,user_id,role) VALUES(?,?,'OWNER')",wid,uid);
   return new WorkspacePrincipal(uid,wid,"Test owner","OWNER","AUTHORIZED_TEST");
 }
 GmailTestTransport stub(WorkspacePrincipal p,AtomicInteger sends,boolean failure){
   return new GmailTestTransport(new ObjectMapper(),new AuthSettings("AUTHORIZED_TEST",false,false,"https://example.org","","",true),p.workspaceId().toString(),"test-client","test-secret","test-refresh","sender@example.org","recipient@example.org"){
      @Override public Accepted send(UUID attempt){sends.incrementAndGet();if(failure)throw new IllegalStateException("Simulated uncertain request");return new Accepted("test-message","test-thread");}
      @Override public boolean checkReply(String thread,String original){assertThat(thread).isEqualTo("test-thread");assertThat(original).isEqualTo("test-message");return true;}
   };
 }
 @Test void exactApprovalAndPersistentSingleAttemptAndReply(){
   var p=owner();var other=owner();var sends=new AtomicInteger();
   var service=new GmailTestService(jdbc,tx,stub(p,sends,false));
   assertThat(service.view(p).state()).isEqualTo("READY");
   assertThatThrownBy(()->service.send(other,"recipient@example.org","SEND TEST")).isInstanceOf(ResponseStatusException.class);
   assertThatThrownBy(()->service.send(p,"other@example.org","SEND TEST")).isInstanceOf(ResponseStatusException.class);
   assertThatThrownBy(()->service.send(p,"recipient@example.org","NO")).isInstanceOf(ResponseStatusException.class);
   assertThatThrownBy(()->service.sync(p)).isInstanceOf(ResponseStatusException.class);
   assertThat(sends.get()).isZero();
   assertThat(service.send(p,"recipient@example.org","SEND TEST").state()).isEqualTo("PROVIDER_ACCEPTED");
   assertThat(service.send(p,"recipient@example.org","SEND TEST").state()).isEqualTo("PROVIDER_ACCEPTED");
   assertThat(sends.get()).isEqualTo(1);
   assertThat(service.sync(p).replyObserved()).isTrue();
 }
 @Test void dueThreadFollowupIsSingleAndRequiresFreshReplyCheck(){
   var p=owner();var followups=new AtomicInteger();
   var transport=new GmailTestTransport(new ObjectMapper(),new AuthSettings("AUTHORIZED_TEST",false,false,"https://example.org","","",true),p.workspaceId().toString(),"test-client","test-secret","test-refresh","sender@example.org","recipient@example.org"){
     @Override public Accepted send(UUID id){return new Accepted("test-message","test-thread");}
     @Override public boolean checkReply(String thread,String original){return false;}
     @Override public Accepted followup(String thread,String original){assertThat(thread).isEqualTo("test-thread");assertThat(original).isEqualTo("test-message");followups.incrementAndGet();return new Accepted("test-followup",thread);}
   };
   var service=new GmailTestService(jdbc,tx,transport);
   service.send(p,"recipient@example.org","SEND TEST");
   assertThatThrownBy(()->service.followup(p,"recipient@example.org","SEND FOLLOWUP TEST")).isInstanceOf(ResponseStatusException.class);
   jdbc.update("UPDATE gmail_test_attempts SET created_at=CURRENT_TIMESTAMP-INTERVAL '8 days' WHERE workspace_id=?",p.workspaceId());
   assertThat(service.view(p).followupDue()).isTrue();
   assertThat(service.followup(p,"recipient@example.org","SEND FOLLOWUP TEST").followupState()).isEqualTo("PROVIDER_ACCEPTED");
   assertThatThrownBy(()->service.followup(p,"recipient@example.org","SEND FOLLOWUP TEST")).isInstanceOf(ResponseStatusException.class);
   assertThat(followups.get()).isEqualTo(1);
 }
 @Test void unknownDeliveryCannotBeRepeated(){
   var p=owner();var sends=new AtomicInteger();
   var service=new GmailTestService(jdbc,tx,stub(p,sends,true));
   assertThat(service.send(p,"recipient@example.org","SEND TEST").state()).isEqualTo("UNKNOWN");
   assertThat(service.send(p,"recipient@example.org","SEND TEST").state()).isEqualTo("UNKNOWN");
   assertThat(sends.get()).isEqualTo(1);
   assertThatThrownBy(()->service.sync(p)).isInstanceOf(ResponseStatusException.class);
 }
}
