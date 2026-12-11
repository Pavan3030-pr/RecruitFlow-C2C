package com.recruitflow.discovery;

import com.recruitflow.identity.IdentityService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class DiscoveryController {
    private final DiscoveryService discovery;
    private final IdentityService identity;
    public DiscoveryController(DiscoveryService discovery,IdentityService identity){this.discovery=discovery;this.identity=identity;}
    public record Search(String source,String keyword,Integer limit){}
    @PostMapping("/discovery/runs")
    public ResponseEntity<DiscoveryService.Run> search(Authentication auth,@RequestBody Search request){
        var principal=identity.requireCurrent(auth);
        var run=discovery.discover(principal,request.source(),request.keyword(),request.limit()==null?50:request.limit());
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore()).body(run);
    }
    public record ApprovedImport(Boolean permissionConfirmed,java.util.List<JobSourcePort.SourcePost> records){}
    @PostMapping("/discovery/import")
    public ResponseEntity<DiscoveryService.Run> importApproved(Authentication auth,@RequestBody ApprovedImport request){
        var result=discovery.importApproved(identity.requireCurrent(auth),request.permissionConfirmed(),request.records());
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore()).body(result);
    }
    @GetMapping("/discovery/runs/{id}")
    public ResponseEntity<DiscoveryService.Run> run(Authentication auth,@PathVariable UUID id){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(discovery.readRun(identity.requireCurrent(auth),id));}
    @GetMapping("/jobs/{id}")
    public ResponseEntity<DiscoveryService.Job> job(Authentication auth,@PathVariable UUID id){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(discovery.readJob(identity.requireCurrent(auth),id));}
    @GetMapping("/jobs")
    public ResponseEntity<DiscoveryService.Page> jobs(Authentication auth,@RequestParam(required=false) String keyword,@RequestParam(required=false) String decision,@RequestParam(required=false) String cursor,@RequestParam(defaultValue="25") int limit){
        if(cursor!=null&&cursor.length()>1024)throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(discovery.list(identity.requireCurrent(auth),keyword,decision,cursor,limit));
    }
}
