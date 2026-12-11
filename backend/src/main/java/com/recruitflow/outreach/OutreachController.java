package com.recruitflow.outreach;
import com.recruitflow.identity.IdentityService;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.*;
@RestController
@RequestMapping("/api/v1")
public class OutreachController {
    private final OutreachService outreach;
    private final IdentityService identity;
    public OutreachController(OutreachService outreach,IdentityService identity){this.outreach=outreach;this.identity=identity;}
    record NewTemplate(String name,String subject,String body){}
    record NewDraft(UUID jobId,UUID contactId,UUID candidateId,UUID templateId){}
    record Batch(UUID jobId,UUID contactId,List<UUID> candidateIds,UUID templateId){}
    record Edit(Integer revision,String contentHash,String subject,String body){}
    record Confirmation(Integer revision,String contentHash){}
    private <T> ResponseEntity<T> ok(T value){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(value);}
    private <T> ResponseEntity<T> created(T value){return ResponseEntity.status(201).cacheControl(CacheControl.noStore()).body(value);}
    @GetMapping("/templates") public ResponseEntity<List<OutreachService.Template>> templates(Authentication a){return ok(outreach.templates(identity.requireCurrent(a)));}
    @PostMapping("/templates") public ResponseEntity<OutreachService.Template> template(Authentication a,@RequestBody NewTemplate r){return created(outreach.createTemplate(identity.requireCurrent(a),r.name(),r.subject(),r.body()));}
    @GetMapping("/drafts") public ResponseEntity<OutreachService.Page<OutreachService.DraftSummary>> drafts(Authentication a,@RequestParam(required=false) String cursor,@RequestParam(defaultValue="25") int limit){return ok(outreach.drafts(identity.requireCurrent(a),cursor,limit));}
    @PostMapping("/drafts") public ResponseEntity<OutreachService.Draft> create(Authentication a,@RequestBody NewDraft r){return created(outreach.create(identity.requireCurrent(a),r.jobId(),r.contactId(),r.candidateId(),r.templateId()));}
    @PostMapping("/drafts/batch") public ResponseEntity<List<OutreachService.Draft>> batch(Authentication a,@RequestBody Batch r){return created(outreach.prepareBatch(identity.requireCurrent(a),r.jobId(),r.contactId(),r.candidateIds(),r.templateId()));}
    @GetMapping("/drafts/{id}") public ResponseEntity<OutreachService.Draft> read(Authentication a,@PathVariable UUID id){return ok(outreach.read(identity.requireCurrent(a),id));}
    @PutMapping("/drafts/{id}") public ResponseEntity<OutreachService.Draft> edit(Authentication a,@PathVariable UUID id,@RequestBody Edit r){return ok(outreach.edit(identity.requireCurrent(a),id,r.revision(),r.contentHash(),r.subject(),r.body()));}
    @PostMapping("/drafts/{id}/approve") public ResponseEntity<OutreachService.Draft> approve(Authentication a,@PathVariable UUID id,@RequestBody Confirmation r){return ok(outreach.approve(identity.requireCurrent(a),id,r.revision(),r.contentHash()));}
    @PostMapping("/drafts/{id}/send") public ResponseEntity<OutreachService.Attempt> send(Authentication a,@PathVariable UUID id,@RequestBody Confirmation r,@RequestHeader("Idempotency-Key") String key){return ok(outreach.send(identity.requireCurrent(a),id,r.revision(),r.contentHash(),key));}
    @GetMapping("/outreach/attempts") public ResponseEntity<OutreachService.Page<OutreachService.Attempt>> attempts(Authentication a,@RequestParam(required=false) String cursor,@RequestParam(defaultValue="25") int limit){return ok(outreach.attempts(identity.requireCurrent(a),cursor,limit));}
    @GetMapping("/outreach/attempts/{id}") public ResponseEntity<OutreachService.Attempt> attempt(Authentication a,@PathVariable UUID id){return ok(outreach.readAttempt(identity.requireCurrent(a),id));}
}
