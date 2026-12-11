package com.recruitflow.candidates;
import org.junit.jupiter.api.Test;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import static org.assertj.core.api.Assertions.*;
class ResumePdfTest{
 @Test void approvedTextSurvivesPdfExport()throws Exception{
  try(var pdf=Loader.loadPDF(ResumePdf.render("Synthetic resume\nSkills: Java, Spring Boot, SQL"))){
   assertThat(new PDFTextStripper().getText(pdf)).contains("Synthetic resume","Skills: Java, Spring Boot, SQL");
  }
 }
}
