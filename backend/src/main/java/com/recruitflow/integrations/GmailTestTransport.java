package com.recruitflow.integrations;

import com.recruitflow.contacts.ContactEmail;
import com.recruitflow.identity.AuthSettings;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;

@Component
@ConditionalOnProperty(name="app.gmail-test.enabled",havingValue="true")
public class GmailTestTransport {
    private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NEVER).build();
    private final ObjectMapper json;
    private final String clientId,secret,refreshToken,sender,recipient;
    public final UUID workspaceId;
    public record Accepted(String messageId,String threadId){}
    public GmailTestTransport(ObjectMapper json,AuthSettings auth,
        @Value("${app.gmail-test.workspace-id}") String workspace,
        @Value("${app.gmail-test.client-id}") String clientId,
        @Value("${app.gmail-test.client-secret}") String secret,
        @Value("${app.gmail-test.refresh-token}") String refreshToken,
        @Value("${app.gmail-test.sender}") String sender,
        @Value("${app.gmail-test.recipient}") String recipient){
        if(!"AUTHORIZED_TEST".equals(auth.mode)||auth.demoEnabled||clientId.isBlank()||secret.isBlank()||refreshToken.isBlank())throw new IllegalStateException("Gmail test requires dedicated authorized mode and credentials");
        this.json=json;this.workspaceId=UUID.fromString(workspace);this.clientId=clientId;this.secret=secret;this.refreshToken=refreshToken;
        this.sender=ContactEmail.canonical(sender).orElseThrow(()->new IllegalStateException("Invalid sender"));
        this.recipient=ContactEmail.canonical(recipient).orElseThrow(()->new IllegalStateException("Invalid test recipient"));
        if(this.sender.equals(this.recipient)||this.sender.endsWith(".invalid")||this.recipient.endsWith(".invalid"))throw new IllegalStateException("Distinct real test mailboxes required");
    }
    public String recipient(){return recipient;}
    static String encode(String v){return URLEncoder.encode(v,StandardCharsets.UTF_8);}
    static String validId(String value){if(value==null||!value.matches("[A-Za-z0-9_-]{1,128}"))throw new IllegalStateException("Invalid Gmail identifier");return value;}
    static String rawMessage(String sender,String recipient,UUID attempt){
        String mime="From: "+sender+"\r\nTo: "+recipient+"\r\nSubject: RecruitFlow authorized connectivity test\r\nMIME-Version: 1.0\r\nContent-Type: text/plain; charset=UTF-8\r\n\r\nThis is an explicitly approved synthetic connectivity test, not a job application.\r\nTest reference: "+attempt+"\r\nReply to this thread only if you have agreed to participate.";
        return Base64.getUrlEncoder().withoutPadding().encodeToString(mime.getBytes(StandardCharsets.UTF_8));
    }
    private JsonNode response(HttpRequest req){
        try{
            var r=http.send(req,HttpResponse.BodyHandlers.ofByteArray());
            if(r.statusCode()<200||r.statusCode()>=300||r.body().length>2_000_000)throw new IllegalStateException("Gmail request not confirmed");
            return json.readTree(r.body());
        }catch(InterruptedException e){Thread.currentThread().interrupt();throw new IllegalStateException("Gmail request interrupted");}
        catch(Exception e){throw new IllegalStateException("Gmail request not confirmed");}
    }
    private String token(){
        String body="grant_type=refresh_token&client_id="+encode(clientId)+"&client_secret="+encode(secret)+"&refresh_token="+encode(refreshToken);
        var r=response(HttpRequest.newBuilder(URI.create("https://oauth2.googleapis.com/token")).timeout(Duration.ofSeconds(10)).header("Content-Type","application/x-www-form-urlencoded").POST(HttpRequest.BodyPublishers.ofString(body)).build());
        String token=r.path("access_token").asText("");
        if(token.isBlank()||token.chars().anyMatch(Character::isISOControl))throw new IllegalStateException("Gmail authorization unavailable");
        return token;
    }
    public Accepted send(UUID attempt){
        String token=token();
        String body=json.writeValueAsString(Map.of("raw",rawMessage(sender,recipient,attempt)));
        var r=response(HttpRequest.newBuilder(URI.create("https://gmail.googleapis.com/gmail/v1/users/me/messages/send")).timeout(Duration.ofSeconds(15)).header("Authorization","Bearer "+token).header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(body)).build());
        return new Accepted(validId(r.path("id").asText("")),validId(r.path("threadId").asText("")));
    }
    static boolean replyPresent(JsonNode thread,String original,String expectedSender){
        for(var message:thread.path("messages")){
            if(original.equals(message.path("id").asText("")))continue;
            boolean sent=false;for(var label:message.path("labelIds"))if("SENT".equals(label.asText()))sent=true;
            if(sent)continue;
            for(var header:message.path("payload").path("headers")){
                if(!"From".equalsIgnoreCase(header.path("name").asText("")))continue;
                String value=header.path("value").asText("").trim();
                int left=value.lastIndexOf('<'),right=value.lastIndexOf('>');
                if(left>=0&&right==value.length()-1&&right>left)value=value.substring(left+1,right);
                if(ContactEmail.canonical(value).filter(expectedSender::equals).isPresent())return true;
            }
        }
        return false;
    }
    public boolean checkReply(String thread,String original){
        String token=token();
        var r=response(HttpRequest.newBuilder(URI.create("https://gmail.googleapis.com/gmail/v1/users/me/threads/"+validId(thread)+"?format=metadata&metadataHeaders=From")).timeout(Duration.ofSeconds(15)).header("Authorization","Bearer "+token).GET().build());
        if(!thread.equals(r.path("id").asText("")))throw new IllegalStateException("Unexpected thread");
        return replyPresent(r,original,recipient);
    }
}
