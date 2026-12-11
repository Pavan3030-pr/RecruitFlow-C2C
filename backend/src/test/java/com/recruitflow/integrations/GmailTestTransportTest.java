package com.recruitflow.integrations;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;
import static org.assertj.core.api.Assertions.*;

class GmailTestTransportTest {
 @Test void testMimeAndThreadEvidence(){
   String raw=GmailTestTransport.rawMessage("sender@example.org","recipient@example.org",UUID.randomUUID());
   String decoded=new String(Base64.getUrlDecoder().decode(raw),StandardCharsets.UTF_8);
   assertThat(decoded).contains("To: recipient@example.org\r\n","not a job application").doesNotContain("Bcc:");
   var mapper=new ObjectMapper();
   var thread=mapper.readTree("""
      {"messages":[{"id":"initial","labelIds":["SENT"],"payload":{"headers":[{"name":"From","value":"recipient@example.org"}]}},
      {"id":"other","payload":{"headers":[{"name":"From","value":"other@example.org"}]}}]}
      """);
   assertThat(GmailTestTransport.replyPresent(thread,"initial","recipient@example.org")).isFalse();
   var replied=mapper.readTree("""
      {"messages":[{"id":"reply","labelIds":["INBOX"],"payload":{"headers":[{"name":"From","value":"Test Recipient <recipient@example.org>"}]}}]}
      """);
   assertThat(GmailTestTransport.replyPresent(replied,"initial","recipient@example.org")).isTrue();
   assertThatThrownBy(()->GmailTestTransport.validId("../other")).isInstanceOf(IllegalStateException.class);
 }
}
