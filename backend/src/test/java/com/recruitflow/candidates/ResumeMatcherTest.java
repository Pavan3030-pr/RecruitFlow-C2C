package com.recruitflow.candidates;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
class ResumeMatcherTest {
    @Test void exactDeclaredSkillsNotFabricated(){
        String original="Synthetic candidate\nSkills: Java, Spring Boot, SQL\nLearning Docker\nNo AWS experience\n";
        var result=ResumeMatcher.match("Java, Spring Boot, SQL, Docker, AWS, Kubernetes",original);
        assertThat(result.matched()).extracting(ResumeMatcher.Evidence::skill).containsExactly("Java","Spring Boot","SQL");
        assertThat(result.missing()).contains("Docker","AWS","Kubernetes");
        assertThat(result.output()).endsWith(original);
        assertThat(result.matched()).allMatch(e->e.line()==2&&e.excerpt().equals("Skills: Java, Spring Boot, SQL"));
        assertThat(ResumeMatcher.match("Java", "Skills: JavaScript").matched()).isEmpty();
        assertThat(ResumeMatcher.match("No recognized technology",original).score()).isNull();
        assertThat(ResumeMatcher.match("Java","Skills: Java\nNo Java experience").matched()).isEmpty();
    }
}
