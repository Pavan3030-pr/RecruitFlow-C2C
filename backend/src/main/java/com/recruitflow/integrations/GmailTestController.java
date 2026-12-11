package com.recruitflow.integrations;

import com.recruitflow.identity.IdentityService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/integrations/gmail-test")
@ConditionalOnProperty(name="app.gmail-test.enabled",havingValue="true")
public class GmailTestController {
    private final IdentityService identity;
    private final GmailTestService gmail;
    public GmailTestController(IdentityService identity,GmailTestService gmail){this.identity=identity;this.gmail=gmail;}
    public record Confirmation(String recipient,String confirmation){}
    @GetMapping public GmailTestService.View view(Authentication auth){return gmail.view(identity.requireCurrent(auth));}
    @PostMapping("/send") public GmailTestService.View send(Authentication auth,@RequestBody Confirmation body){return gmail.send(identity.requireCurrent(auth),body.recipient(),body.confirmation());}
    @PostMapping("/follow-up") public GmailTestService.View followup(Authentication auth,@RequestBody Confirmation body){return gmail.followup(identity.requireCurrent(auth),body.recipient(),body.confirmation());}
    @PostMapping("/opt-out") public GmailTestService.View optOut(Authentication auth){return gmail.optOut(identity.requireCurrent(auth));}
    @PostMapping("/sync") public GmailTestService.View sync(Authentication auth){return gmail.sync(identity.requireCurrent(auth));}
}
