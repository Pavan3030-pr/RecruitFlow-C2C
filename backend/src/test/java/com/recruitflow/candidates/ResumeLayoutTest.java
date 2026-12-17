package com.recruitflow.candidates;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;
import static org.assertj.core.api.Assertions.*;

class ResumeLayoutTest {
    private static String enc(byte[] bytes){return Base64.getEncoder().encodeToString(bytes);}
    private static Map<String,byte[]> parts(byte[] bytes)throws IOException{
        var result=new LinkedHashMap<String,byte[]>();
        try(var zip=new ZipInputStream(new ByteArrayInputStream(bytes))){for(ZipEntry e;(e=zip.getNextEntry())!=null;)result.put(e.getName(),zip.readAllBytes());}
        return result;
    }
    private static byte[] zip(Map<String,byte[]> parts)throws IOException{
        var output=new ByteArrayOutputStream();try(var z=new ZipOutputStream(output)){for(var e:parts.entrySet()){z.putNextEntry(new ZipEntry(e.getKey()));z.write(e.getValue());z.closeEntry();}}return output.toByteArray();
    }
    private static byte[] bytes(String s){return s.getBytes(StandardCharsets.UTF_8);}
    private static String string(byte[] b){return new String(b,StandardCharsets.UTF_8);}
    @Test void preservesDocxPartsAndOriginalParagraphs()throws Exception{
        String original="Synthetic candidate\nSkills: Java, SQL";
        var parts=parts(ResumeDocument.docx(original));
        parts.put("word/document.xml",bytes(string(parts.get("word/document.xml")).replace("<w:rPr>","<w:rPr><w:b/>")));
        parts.put("word/styles.xml",bytes("<w:styles xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"/>"));
        var source=ResumeLayout.decode("docx",enc(zip(parts)));
        assertThat(ResumeLayout.text(source)).isEqualTo(original);
        var result=ResumeLayout.append(source,original,"Relevant declared skills: Java\n\n"+original);
        var output=parts(result.bytes());
        assertThat(output.keySet()).containsExactlyElementsOf(parts.keySet());
        for(String name:parts.keySet())if(!name.equals("word/document.xml"))assertThat(output.get(name)).isEqualTo(parts.get(name));
        String xml=string(output.get("word/document.xml"));
        assertThat(xml).contains("<w:b","Synthetic candidate","Skills: Java, SQL","Job-specific evidence","Relevant declared skills: Java","pageBreakBefore","sectPr");
        assertThat(xml.indexOf("Skills: Java, SQL")).isLessThan(xml.indexOf("Job-specific evidence"));
        assertThat(ResumeLayout.hash(original,source)).isNotEqualTo(ResumeLayout.hash(original,new ResumeLayout.Source("docx",ResumeDocument.docx(original))));
    }
    @Test void preservesPdfOriginalPageContentAndAppendsEvidence()throws Exception{
        String text="Synthetic candidate\nSkills: Java, SQL";
        byte[] original=ResumePdf.render(text);
        var source=ResumeLayout.decode("pdf",enc(original));
        String extracted=ResumeLayout.text(source);
        assertThat(extracted).contains("Synthetic candidate","Skills: Java, SQL");
        byte[] output=ResumeLayout.append(source,extracted,"Relevant declared skills: Java\n\n"+extracted).bytes();
        try(var a=Loader.loadPDF(original);var b=Loader.loadPDF(output)){
            assertThat(b.getNumberOfPages()).isEqualTo(a.getNumberOfPages()+1);
            try(var left=a.getPage(0).getContents();var right=b.getPage(0).getContents()){assertThat(right.readAllBytes()).isEqualTo(left.readAllBytes());}
            assertThat(b.getPage(0).getMediaBox().getWidth()).isEqualTo(a.getPage(0).getMediaBox().getWidth());
            var stripper=new PDFTextStripper();stripper.setStartPage(2);stripper.setEndPage(2);
            assertThat(stripper.getText(b)).contains("Job-specific evidence","Relevant declared skills: Java");
        }
    }
    @Test void rejectsUnsafeOrOversizedSources()throws Exception{
        assertThatThrownBy(()->ResumeLayout.decode("exe","QQ==")).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(()->ResumeLayout.decode("pdf",enc(new byte[ResumeLayout.MAX_SOURCE_BYTES+1]))).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(()->ResumeLayout.text(ResumeLayout.decode("pdf","QQ=="))).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(()->ResumeLayout.append(new ResumeLayout.Source("docx",ResumeDocument.docx("original")),"original","changed")).isInstanceOf(ResponseStatusException.class);
        var dtd=parts(ResumeDocument.docx("Synthetic candidate"));
        dtd.put("word/document.xml",bytes("<!DOCTYPE bad [<!ENTITY ext SYSTEM 'file:///etc/passwd'>]><bad>&ext;</bad>"));
        assertThatThrownBy(()->ResumeLayout.text(new ResumeLayout.Source("docx",zip(dtd)))).isInstanceOf(ResponseStatusException.class);
        var external=parts(ResumeDocument.docx("Synthetic candidate"));
        external.put("word/_rels/document.xml.rels",bytes("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"bad\" Type=\"https://example.invalid/attachedTemplate\" Target=\"https://example.invalid/template\" TargetMode=\"External\"/></Relationships>"));
        assertThatThrownBy(()->ResumeLayout.text(new ResumeLayout.Source("docx",zip(external)))).isInstanceOf(ResponseStatusException.class);
    }
}
