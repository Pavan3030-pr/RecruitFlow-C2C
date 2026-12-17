package com.recruitflow.outreach;
import org.junit.jupiter.api.Test;
import java.util.Map;
import static org.assertj.core.api.Assertions.*;
class TemplateRendererTest {
    @Test void placeholdersAndContentHash(){
        TemplateRenderer.validateTemplate("{{role}}","Hello {{contact_name}}");
        assertThat(TemplateRenderer.render("Hello {{contact_name}}",Map.of("contact_name","$Recruiter"))).isEqualTo("Hello $Recruiter");
        assertThatThrownBy(()->TemplateRenderer.validateTemplate("{{unknown}}","Body")).isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
        assertThatThrownBy(()->TemplateRenderer.render("{{role}}",Map.of())).isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
        assertThatThrownBy(()->TemplateRenderer.validate("Hello\r\nBcc: x","Body",true)).isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
        assertThat(TemplateRenderer.hash("ab","c")).isNotEqualTo(TemplateRenderer.hash("a","bc"));
        assertThat(TemplateRenderer.hash("a","b")).isEqualTo(TemplateRenderer.hash("a","b"));
    }
    @Test void hookIsJobEvidenceNotInventedExperience(){
        assertThat(TemplateRenderer.withJobHook("Hello",java.util.List.of("Java","SQL","Java","Kafka","Docker"))).isEqualTo("Hello\n\nJob requirements identified: Java, SQL, Kafka.");
    }
}
