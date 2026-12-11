package com.recruitflow.discovery;
import org.junit.jupiter.api.Test;
import java.time.Instant;
import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;
class DemoJobSourceTest {
    @Test void allAssessmentKeywordsAndDeterministicProvenance(){
        var source=new DemoJobSource();
        Instant now=Instant.parse("2026-12-11T03:00:00Z");
        for(String word:List.of("Java Developer","C2C","Bench","Sales","W2","Full-Time","Hotlist")){
            assertThat(source.search(word,100,now)).isNotEmpty().allMatch(p->p.sourceUrl().startsWith("https://example.invalid/"));
            assertThat(source.search(word,100,now)).isEqualTo(source.search(word,100,now));
            assertThat(source.search(word,1,now)).hasSize(1);
        }
        assertThat(source.search("no matching keyword",100,now)).isEmpty();
        assertThat(source.search("Java Developer",100,now)).anyMatch(p->p.publishedAt()==null);
        assertThat(source.search("Java Developer",100,now)).anyMatch(p->p.publishedAt()!=null&&p.publishedAt().isAfter(now));
    }
}
