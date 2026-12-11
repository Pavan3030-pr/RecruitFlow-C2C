package com.recruitflow.candidates;
import com.recruitflow.identity.IdentityService;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.*;
@RestController
@RequestMapping("/api/v1/candidates")
public class CandidateController {
    private final CandidateService candidates;
    private final IdentityService identities;
    public CandidateController(CandidateService candidates,IdentityService identities){this.candidates=candidates;this.identities=identities;}
    record Create(String name,String summary,Boolean syntheticAcknowledged){}
    record Edit(Long version,String name,String summary){}
    record Consent(Long version,String state,String reason){}
    private <T> ResponseEntity<T> ok(T data){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(data);}
    @GetMapping public ResponseEntity<CandidateService.Page> list(Authentication a,@RequestParam(required=false) String cursor,@RequestParam(defaultValue="25") int limit,@RequestParam(required=false) String consentState){return ok(candidates.list(identities.requireCurrent(a),cursor,limit,consentState));}
    @GetMapping("/{id}") public ResponseEntity<CandidateService.Candidate> read(Authentication a,@PathVariable UUID id){return ok(candidates.read(identities.requireCurrent(a),id));}
    @PostMapping public ResponseEntity<CandidateService.Candidate> create(Authentication a,@RequestBody Create r){return ResponseEntity.status(201).cacheControl(CacheControl.noStore()).body(candidates.create(identities.requireCurrent(a),r.name(),r.summary(),r.syntheticAcknowledged()));}
    @PutMapping("/{id}") public ResponseEntity<CandidateService.Candidate> edit(Authentication a,@PathVariable UUID id,@RequestBody Edit r){return ok(candidates.edit(identities.requireCurrent(a),id,r.version(),r.name(),r.summary()));}
    @PutMapping("/{id}/consent") public ResponseEntity<CandidateService.Candidate> consent(Authentication a,@PathVariable UUID id,@RequestBody Consent r){return ok(candidates.consent(identities.requireCurrent(a),id,r.version(),r.state(),r.reason()));}
    @GetMapping("/{id}/consent-history") public ResponseEntity<List<CandidateService.ConsentEvent>> history(Authentication a,@PathVariable UUID id){return ok(candidates.history(identities.requireCurrent(a),id));}
    @DeleteMapping("/{id}") public ResponseEntity<Void> delete(Authentication a,@PathVariable UUID id,@RequestParam Long version){candidates.delete(identities.requireCurrent(a),id,version);return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();}
}
