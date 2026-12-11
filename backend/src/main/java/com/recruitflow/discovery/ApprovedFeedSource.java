package com.recruitflow.discovery;
import com.recruitflow.identity.AuthSettings;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;

@Component
@ConditionalOnProperty(name="app.approved-feed.enabled",havingValue="true")
public class ApprovedFeedSource implements JobSourcePort {
 private final HttpClient client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).followRedirects(HttpClient.Redirect.NEVER).build();
 private final ObjectMapper json;private final URI endpoint;private final String token;
 public final UUID workspaceId;
 public ApprovedFeedSource(ObjectMapper json,AuthSettings auth,@Value("${app.approved-feed.url}") String url,
 @Value("${app.approved-feed.token}") String token,@Value("${app.approved-feed.workspace-id}") String workspace){
  if(!Set.of("AUTHORIZED_TEST","ASSESSMENT").contains(auth.mode)||(auth.demoEnabled&&!"ASSESSMENT".equals(auth.mode)))throw new IllegalStateException("Authorized feed requires private deployment");
  this.json=json;this.endpoint=validate(url);this.token=token;this.workspaceId=UUID.fromString(workspace);
  if(token.isBlank()||token.chars().anyMatch(Character::isISOControl))throw new IllegalStateException("Approved feed credentials required");
 }
 static URI validate(String url){
  URI u=URI.create(url);String h=u.getHost();
  if(!"https".equals(u.getScheme())||h==null||!h.contains(".")||h.matches("[0-9.]+")||h.endsWith(".local")||h.endsWith(".invalid")||u.getUserInfo()!=null||u.getQuery()!=null||u.getFragment()!=null||u.getPort()!=-1&&u.getPort()!=443)throw new IllegalStateException("Approved feed requires a fixed public HTTPS endpoint");
  return u;
 }
 public String source(){return "APPROVED";}
 public List<SourcePost> search(String keyword,int limit,Instant now){
  try{
   String query="?keyword="+URLEncoder.encode(keyword,StandardCharsets.UTF_8)+"&country=US&publishedAfter="+URLEncoder.encode(now.minus(Duration.ofHours(24)).toString(),StandardCharsets.UTF_8)+"&limit="+limit;
   var request=HttpRequest.newBuilder(URI.create(endpoint+query)).timeout(Duration.ofSeconds(10)).header("Accept","application/json").header("Authorization","Bearer "+token).GET().build();
   var result=client.send(request,HttpResponse.BodyHandlers.ofInputStream());
   try(var input=result.body()){
    if(result.statusCode()!=200)throw new IllegalStateException("Provider rejected request");
    byte[] body=input.readNBytes(1_000_001);if(body.length>1_000_000)throw new IllegalStateException("Provider response too large");
    var tree=json.readTree(body);if(!tree.isArray()||tree.size()>limit)throw new IllegalStateException("Invalid provider response");
    var records=new ArrayList<SourcePost>();for(var node:tree){
     var post=json.treeToValue(node,SourcePost.class);
     if(post==null||post.sourceUrl()==null||post.publishedAt()==null)throw new IllegalStateException("Missing source provenance");
     var uri=validate(post.sourceUrl().split("\\?",2)[0]);if(uri.getHost().equals("example.com")||uri.getHost().endsWith(".example.com"))throw new IllegalStateException("Synthetic source");
     records.add(post);
    }
    return List.copyOf(records);
   }
  }catch(InterruptedException ex){Thread.currentThread().interrupt();throw new IllegalStateException("Provider interrupted");}
  catch(Exception ex){throw new IllegalStateException("Authorized provider unavailable");}
 }
}
