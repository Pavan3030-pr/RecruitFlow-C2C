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
    @Test void highlightsOriginalExperienceNotInventedClaims(){
        String original="Skills: Java, Spring Boot, Kafka\nBuilt a Java service for inventory management.\nDeveloped Spring Boot APIs for synthetic records.\nLearning Kafka for future work.";
        var result=ResumeMatcher.match("Java Spring Boot Kafka",original);
        assertThat(result.output()).contains("Relevant original experience:","Built a Java service for inventory management.","Developed Spring Boot APIs for synthetic records.").endsWith(original);
        assertThat(result.output().substring(0,result.output().length()-original.length())).doesNotContain("Learning Kafka");
        assertThat(ResumeMatcher.requiredTechnologies("Kafka, Docker, PostgreSQL, Terraform")).contains("Kafka","Docker","PostgreSQL","Terraform");
    }
}
