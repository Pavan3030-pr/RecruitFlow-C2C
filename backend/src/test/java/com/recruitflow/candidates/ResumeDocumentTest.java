package com.recruitflow.candidates;
import org.junit.jupiter.api.Test;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;
import static org.assertj.core.api.Assertions.*;
class ResumeDocumentTest {
 @Test void packagesApprovedTextWithoutXmlInjection()throws Exception{
  var parts=new HashMap<String,String>();
  try(var z=new ZipInputStream(new ByteArrayInputStream(ResumeDocument.docx("Skills: Java & SQL\n<approved>")))){
   for(ZipEntry e;(e=z.getNextEntry())!=null;)parts.put(e.getName(),new String(z.readAllBytes(),StandardCharsets.UTF_8));
  }
  assertThat(parts.keySet()).containsExactlyInAnyOrder("[Content_Types].xml","_rels/.rels","word/document.xml");
  assertThat(parts.get("word/document.xml")).contains("Java &amp; SQL","&lt;approved&gt;").doesNotContain("<approved>");
 }
}
