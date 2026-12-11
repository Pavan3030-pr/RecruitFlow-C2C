package com.recruitflow.contacts;

import com.recruitflow.identity.IdentityService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class ContactController {
    private final ContactService contacts;
    private final IdentityService identities;
    public ContactController(ContactService contacts,IdentityService identities){this.contacts=contacts;this.identities=identities;}
    public record Review(String state,Long version,String reason){}
    public record Suppression(String reason){}
    @GetMapping("/contacts")
    public ResponseEntity<ContactService.Page> list(Authentication auth,@RequestParam(required=false) UUID jobId,
        @RequestParam(required=false) String reviewState,@RequestParam(required=false) String effectiveState,@RequestParam(required=false) String keyword,@RequestParam(required=false) String cursor,@RequestParam(defaultValue="25") int limit){
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(contacts.list(identities.requireCurrent(auth),jobId,reviewState,effectiveState,keyword,cursor,limit));
    }
    @PostMapping("/jobs/{jobId}/contacts/{contactId}/review")
    public ResponseEntity<ContactService.Contact> review(Authentication auth,@PathVariable UUID jobId,@PathVariable UUID contactId,@RequestBody Review review){
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(contacts.review(identities.requireCurrent(auth),jobId,contactId,review.state(),review.version(),review.reason()));
    }
    @PutMapping("/suppressions/{contactId}")
    public ResponseEntity<Void> suppress(Authentication auth,@PathVariable UUID contactId,@RequestBody Suppression suppression){
        contacts.suppress(identities.requireCurrent(auth),contactId,suppression.reason());
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }
}
