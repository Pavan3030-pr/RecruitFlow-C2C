package com.recruitflow.analytics;
import com.recruitflow.identity.IdentityService;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
@RestController
@RequestMapping("/api/v1/audit")
public class AuditController {
    private final AuditService audit;private final IdentityService identities;
    public AuditController(AuditService audit,IdentityService identities){this.audit=audit;this.identities=identities;}
    @GetMapping public ResponseEntity<AuditService.Page> list(Authentication a,@RequestParam(required=false) String category,@RequestParam(required=false) String cursor,@RequestParam(defaultValue="25") int limit){
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(audit.list(identities.requireCurrent(a),category,cursor,limit));
    }
}
