package com.recruitflow.conversations;

import com.recruitflow.identity.IdentityService;
import com.recruitflow.outreach.OutreachService;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class ConversationController {
    private final ConversationService conversations;
    private final OutreachService outreach;
    private final IdentityService identity;
    public ConversationController(ConversationService conversations,OutreachService outreach,IdentityService identity){
        this.conversations=conversations;this.outreach=outreach;this.identity=identity;
    }
    record RecordEvent(String type){}
    @GetMapping("/outreach/attempts/{id}/conversation")
    public ResponseEntity<ConversationService.Thread> read(Authentication a,@PathVariable UUID id){
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(conversations.read(identity.requireCurrent(a),id));
    }
    @PostMapping("/outreach/attempts/{id}/events")
    public ResponseEntity<ConversationService.Thread> event(Authentication a,@PathVariable UUID id,@RequestBody RecordEvent r,@RequestHeader("Idempotency-Key") String key){
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(conversations.record(identity.requireCurrent(a),id,r.type(),key));
    }
    @PostMapping("/drafts/{id}/follow-up")
    public ResponseEntity<OutreachService.Draft> followup(Authentication a,@PathVariable UUID id){
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(outreach.createFollowup(identity.requireCurrent(a),id));
    }
}
