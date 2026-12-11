package com.recruitflow.discovery;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
class ApplicationContactExtractorTest{
 @Test void onlyExplicitApplicationLines(){
  var contacts=ApplicationContactExtractor.extract("Java C2C role\nSend your resume to Apply@staffing.example.edu\nApply: apply@staffing.example.edu\nPrivacy: privacy@staffing.example.edu\nDo not apply via private@staffing.example.edu\nPersonal email other@staffing.example.edu");
  assertThat(contacts).hasSize(1);assertThat(contacts.getFirst().email()).isEqualTo("apply@staffing.example.edu");assertThat(contacts.getFirst().applicationUsePermitted()).isTrue();
 }
}
