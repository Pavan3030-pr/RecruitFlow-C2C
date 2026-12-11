package com.recruitflow.candidates;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.assertj.core.api.Assertions.*;
class ResumeAiPrioritizerTest{
 @Test void rejectsUnsupportedOrDuplicatedModelSkills(){
  assertThat(ResumeAiPrioritizer.validateOrder(List.of("Java","SQL"),List.of("SQL","Java"))).containsExactly("SQL","Java");
  assertThatThrownBy(()->ResumeAiPrioritizer.validateOrder(List.of("Java","SQL"),List.of("Java","AWS"))).isInstanceOf(IllegalStateException.class);
  assertThatThrownBy(()->ResumeAiPrioritizer.validateOrder(List.of("Java","SQL"),List.of("Java","Java"))).isInstanceOf(IllegalStateException.class);
 }
}
