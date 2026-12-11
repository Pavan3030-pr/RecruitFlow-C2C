package com.recruitflow.integrations;
import com.recruitflow.candidates.ResumeAiPrioritizer;
import com.recruitflow.candidates.ResumeMatcher;
import com.recruitflow.identity.IdentityService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;

@RestController
@RequestMapping("/api/v1/integrations/ai-test")
public class AiTestController {
 private final IdentityService identities;private final ObjectProvider<ResumeAiPrioritizer> providers;
 public AiTestController(IdentityService identities,ObjectProvider<ResumeAiPrioritizer> providers){this.identities=identities;this.providers=providers;}
 private void owner(Authentication auth){var p=identities.requireCurrent(auth);if(!"AUTHORIZED_TEST".equals(p.workspaceMode())||!"OWNER".equals(p.role()))throw new ResponseStatusException(HttpStatus.FORBIDDEN);}
 record Result(boolean configured,String state,List<String> skills){}
 @GetMapping public Result state(Authentication auth){owner(auth);return new Result(providers.getIfAvailable()!=null,"NOT_TESTED",List.of());}
 @PostMapping("/check") public Result check(Authentication auth){
  owner(auth);var provider=providers.getIfAvailable();if(provider==null)throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"AI not configured");
  String original="Synthetic test profile\nSkills: Java, Spring Boot, SQL";
  var matched=ResumeMatcher.match("Java Spring Boot SQL",original);
  try{var result=provider.prioritize(matched,original);return new Result(true,"VERIFIED",result.matched().stream().map(ResumeMatcher.Evidence::skill).toList());}
  catch(RuntimeException ex){throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Free model unavailable or invalid result");}
 }
}
