package com.recruitflow.candidates;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;

@Component
@ConditionalOnProperty(name="app.resume-ai.enabled",havingValue="true")
public class ResumeAiPrioritizer {
 public static final String VERSION="keyword-evidence-free-model-priority-v1";
 private final ObjectMapper json;
 private final String key,model;
 private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).followRedirects(HttpClient.Redirect.NEVER).build();
 public ResumeAiPrioritizer(ObjectMapper json,@Value("${app.resume-ai.key}") String key,@Value("${app.resume-ai.model}") String model){
  if(key.isBlank()||key.chars().anyMatch(Character::isISOControl)||!model.matches("[A-Za-z0-9._-]+/[A-Za-z0-9._-]+:free"))throw new IllegalStateException("Explicit free-model configuration required");
  this.json=json;this.key=key;this.model=model;
 }
 static List<String> validateOrder(List<String> expected,List<String> returned){
  if(returned==null||returned.size()!=expected.size()||new HashSet<>(returned).size()!=returned.size()||!new HashSet<>(expected).equals(new HashSet<>(returned)))throw new IllegalStateException("Model output does not match evidence");
  return List.copyOf(returned);
 }
 public ResumeMatcher.Match prioritize(ResumeMatcher.Match evidence,String original){
  var skills=evidence.matched().stream().map(ResumeMatcher.Evidence::skill).toList();
  if(skills.isEmpty())return evidence;
  try{
   // Only canonical dictionary terms leave the server. No personal data, resume prose or source text.
   String prompt="Return a JSON array containing exactly these verified skill names, ordered by relevance to the required skill names. Do not add or remove any skill. Verified: "+json.writeValueAsString(skills)+". Required: "+json.writeValueAsString(evidence.required());
   String body=json.writeValueAsString(Map.of("model",model,"messages",List.of(Map.of("role","user","content",prompt)),"max_tokens",400,"temperature",0));
   var req=HttpRequest.newBuilder(URI.create("https://openrouter.ai/api/v1/chat/completions")).timeout(Duration.ofSeconds(12)).header("Authorization","Bearer "+key).header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(body)).build();
   var response=http.send(req,HttpResponse.BodyHandlers.ofInputStream());
   try(var input=response.body()){
    if(response.statusCode()!=200)throw new IllegalStateException("Free model unavailable");
    byte[] bytes=input.readNBytes(100001);if(bytes.length>100000)throw new IllegalStateException("Model response too large");
    String content=json.readTree(bytes).path("choices").path(0).path("message").path("content").asText("");
    var order=json.readTree(content);if(!order.isArray())throw new IllegalStateException("Invalid model output");
    List<String> result=new ArrayList<>();for(var item:order){if(!item.isTextual())throw new IllegalStateException("Invalid model item");result.add(item.asText());}
    var ranked=validateOrder(skills,result);
    Map<String,ResumeMatcher.Evidence> map=new HashMap<>();for(var match:evidence.matched())map.put(match.skill(),match);
    return new ResumeMatcher.Match(evidence.required(),ranked.stream().map(map::get).toList(),evidence.missing(),"Relevant declared skills: "+String.join(", ",ranked)+"\n\n"+original);
   }
  }catch(InterruptedException ex){Thread.currentThread().interrupt();throw new IllegalStateException("AI request interrupted");}
  catch(Exception ex){throw new IllegalStateException("Free model result could not be verified");}
 }
}
