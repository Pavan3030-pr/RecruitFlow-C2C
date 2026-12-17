package com.recruitflow.candidates;
import com.recruitflow.identity.IdentityService;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.*;
@RestController
@RequestMapping("/api/v1/candidates/{candidate}/resumes")
public class ResumeController {
    private final ResumeService resumes;private final IdentityService identity;
    public ResumeController(ResumeService resumes,IdentityService identity){this.resumes=resumes;this.identity=identity;}
    record Upload(String title,String text,Boolean syntheticAcknowledged){}
    record Match(UUID jobId,Boolean useAi){}
    record ImportDocument(String title,String format,String data,Boolean syntheticAcknowledged){}
    record LayoutExport(UUID matchId,String format,String data){}
    record Approve(UUID matchId,String outputHash){}
    private <T> ResponseEntity<T> ok(T data){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(data);}
    @GetMapping public ResponseEntity<List<ResumeService.Summary>> list(Authentication a,@PathVariable UUID candidate){return ok(resumes.list(identity.requireCurrent(a),candidate));}
    @PostMapping public ResponseEntity<ResumeService.Resume> upload(Authentication a,@PathVariable UUID candidate,@RequestBody Upload r){return ResponseEntity.status(201).cacheControl(CacheControl.noStore()).body(resumes.upload(identity.requireCurrent(a),candidate,r.title(),r.text(),r.syntheticAcknowledged()));}
    @PostMapping("/import-document") public ResponseEntity<ResumeService.Resume> importDocument(Authentication a,@PathVariable UUID candidate,@RequestBody ImportDocument body){
        return ResponseEntity.status(201).cacheControl(CacheControl.noStore()).body(resumes.importDocument(identity.requireCurrent(a),candidate,body.title(),body.format(),body.data(),body.syntheticAcknowledged()));
    }
    @PostMapping("/{resume}/layout-export") public ResponseEntity<byte[]> layoutExport(Authentication a,@PathVariable UUID candidate,@PathVariable UUID resume,@RequestBody LayoutExport body){
        var result=resumes.exportLayout(identity.requireCurrent(a),candidate,resume,body.matchId(),body.format(),body.data());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .contentType("pdf".equals(result.format())?MediaType.APPLICATION_PDF:MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.wordprocessingml.document"))
            .header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=layout-preserved-synthetic-resume."+result.format())
            .body(result.bytes());
    }
    @GetMapping("/{resume}") public ResponseEntity<ResumeService.Resume> read(Authentication a,@PathVariable UUID candidate,@PathVariable UUID resume){return ok(resumes.read(identity.requireCurrent(a),candidate,resume));}
    @PostMapping("/{resume}/match") public ResponseEntity<ResumeService.Preview> match(Authentication a,@PathVariable UUID candidate,@PathVariable UUID resume,@RequestBody Match r){return ok(resumes.match(identity.requireCurrent(a),candidate,resume,r.jobId(),Boolean.TRUE.equals(r.useAi())));}
    @PostMapping("/{resume}/approve") public ResponseEntity<Void> approve(Authentication a,@PathVariable UUID candidate,@PathVariable UUID resume,@RequestBody Approve r){resumes.approve(identity.requireCurrent(a),candidate,resume,r.matchId(),r.outputHash());return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();}
    @GetMapping("/{resume}/export") public ResponseEntity<String> export(Authentication a,@PathVariable UUID candidate,@PathVariable UUID resume,@RequestParam UUID matchId){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(new MediaType("text","plain",java.nio.charset.StandardCharsets.UTF_8)).header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=\"tailored-synthetic-resume.txt\"").body(resumes.export(identity.requireCurrent(a),candidate,resume,matchId));}
    @GetMapping("/{resume}/document")
    public ResponseEntity<byte[]> document(Authentication a,@PathVariable UUID candidate,@PathVariable UUID resume,@RequestParam UUID matchId){
        String approved=resumes.export(identity.requireCurrent(a),candidate,resume,matchId);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.wordprocessingml.document"))
            .header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=tailored-synthetic-resume.docx")
            .body(ResumeDocument.docx(approved));
    }
    @GetMapping("/{resume}/pdf")
    public ResponseEntity<byte[]> pdf(Authentication a,@PathVariable UUID candidate,@PathVariable UUID resume,@RequestParam UUID matchId){
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.APPLICATION_PDF)
            .header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=tailored-synthetic-resume.pdf")
            .body(ResumePdf.render(resumes.export(identity.requireCurrent(a),candidate,resume,matchId)));
    }
    @DeleteMapping("/{resume}") public ResponseEntity<Void> delete(Authentication a,@PathVariable UUID candidate,@PathVariable UUID resume){resumes.delete(identity.requireCurrent(a),candidate,resume);return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();}
}
