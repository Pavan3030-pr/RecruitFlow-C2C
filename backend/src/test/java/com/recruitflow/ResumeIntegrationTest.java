package com.recruitflow;
import com.recruitflow.candidates.*;
import com.recruitflow.identity.IdentityService;
import com.recruitflow.discovery.DiscoveryService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.web.server.ResponseStatusException;
import static org.assertj.core.api.Assertions.*;
@SpringBootTest(properties={"app.auth.demo-enabled=true","app.auth.mode=DEMO","app.auth.linkedin-enabled=false"})
class ResumeIntegrationTest {
    @Autowired IdentityService identity;@Autowired CandidateService candidates;@Autowired ResumeService resumes;@Autowired DiscoveryService discovery;
    void status(int code,org.assertj.core.api.ThrowableAssert.ThrowingCallable call){assertThatThrownBy(call).isInstanceOfSatisfying(ResponseStatusException.class,e->assertThat(e.getStatusCode().value()).isEqualTo(code));}
    @Test void evidenceApprovalConsentAndIsolation(){
        var p=identity.createDemo();var other=identity.createDemo();var c=candidates.list(p,null,25,null).items().getFirst();
        discovery.discover(p,"DEMO","Java Developer",50);
        var j=discovery.list(p,null,"ELIGIBLE",null,25).items().stream().filter(x->x.description().contains("Spring Boot")).findFirst().orElseThrow();
        String original="Synthetic resume\nSkills: Java, Spring Boot\nNo AWS experience\n";
        status(400,()->resumes.upload(p,c.id(),"Demo",original,false));
        var r=resumes.upload(p,c.id(),"Demo",original,true);
        assertThat(resumes.upload(p,c.id(),"Duplicate",original,true).id()).isEqualTo(r.id());
        status(404,()->resumes.read(other,c.id(),r.id()));
        var m=resumes.match(p,c.id(),r.id(),j.id());
        assertThat(m.matched()).extracting(ResumeMatcher.Evidence::skill).contains("Java","Spring Boot");
        assertThat(m.output()).endsWith(original);
        status(409,()->resumes.export(p,c.id(),r.id(),m.id()));
        status(409,()->resumes.approve(p,c.id(),r.id(),m.id(),"wrong"));
        resumes.approve(p,c.id(),r.id(),m.id(),m.outputHash());
        assertThat(resumes.export(p,c.id(),r.id(),m.id())).isEqualTo(m.output());
        var revoked=candidates.consent(p,c.id(),c.version(),"REVOKED","Synthetic withdrawal");
        status(422,()->resumes.export(p,c.id(),r.id(),m.id()));
        var granted=candidates.consent(p,c.id(),revoked.version(),"GRANTED","Synthetic renewal");
        status(409,()->resumes.export(p,c.id(),r.id(),m.id()));
        candidates.delete(p,c.id(),granted.version());
        status(404,()->resumes.read(p,c.id(),r.id()));
    }

    @Test void documentImportBindsExactFileAndApprovedRevision(){
        var p=identity.createDemo();var other=identity.createDemo();var c=candidates.list(p,null,25,null).items().getFirst();
        discovery.discover(p,"DEMO","Java Developer",50);
        var j=discovery.list(p,null,"ELIGIBLE",null,25).items().getFirst();
        String original="Synthetic candidate\nSkills: Java, Spring Boot";
        String source=java.util.Base64.getEncoder().encodeToString(ResumeDocument.docx(original));
        status(400,()->resumes.importDocument(p,c.id(),"Source","docx",source,false));
        var r=resumes.importDocument(p,c.id(),"Source","docx",source,true);
        assertThat(r.layoutSource()).isTrue();
        assertThat(r.originalText()).isEqualTo(original);
        assertThat(resumes.importDocument(p,c.id(),"Duplicate source","docx",source,true).id()).isEqualTo(r.id());
        assertThat(resumes.upload(p,c.id(),"Plain text",original,true).layoutSource()).isFalse();
        var rejected=discovery.list(p,null,"REJECTED",null,25).items().getFirst();
        status(422,()->resumes.match(p,c.id(),r.id(),rejected.id()));
        var m=resumes.match(p,c.id(),r.id(),j.id());
        status(409,()->resumes.exportLayout(p,c.id(),r.id(),m.id(),"docx",source));
        resumes.approve(p,c.id(),r.id(),m.id(),m.outputHash());
        assertThat(resumes.exportLayout(p,c.id(),r.id(),m.id(),"docx",source).bytes()).startsWith((byte)'P',(byte)'K');
        String different=java.util.Base64.getEncoder().encodeToString(ResumeDocument.docx(original+"\nNew text"));
        status(409,()->resumes.exportLayout(p,c.id(),r.id(),m.id(),"docx",different));
        status(404,()->resumes.exportLayout(other,c.id(),r.id(),m.id(),"docx",source));
        candidates.consent(p,c.id(),c.version(),"REVOKED","Synthetic withdrawal");
        status(422,()->resumes.exportLayout(p,c.id(),r.id(),m.id(),"docx",source));
    }
}
