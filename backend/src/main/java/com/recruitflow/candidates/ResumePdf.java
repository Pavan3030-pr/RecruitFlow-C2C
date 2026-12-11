package com.recruitflow.candidates;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.io.*;
import java.util.*;

public final class ResumePdf {
 private ResumePdf(){}
 public static byte[] render(String text){
  if(text==null||text.length()>30000)throw new IllegalArgumentException("Invalid approved text");
  try(var doc=new PDDocument();var out=new ByteArrayOutputStream()){
   var font=new PDType1Font(Standard14Fonts.FontName.HELVETICA);
   List<String> lines=new ArrayList<>();
   for(String original:text.replace("\t","    ").split("\\R",-1)){
    StringBuilder line=new StringBuilder();
    for(int i=0;i<original.length();){
     int cp=original.codePointAt(i);String next=new String(Character.toChars(cp));i+=Character.charCount(cp);
     // Fail explicitly rather than changing approved content when the font lacks a glyph.
     if(font.getStringWidth(next)>0&&font.getStringWidth(line+next)*10.5/1000>487){lines.add(line.toString());line.setLength(0);}
     line.append(next);
    }
    lines.add(line.toString());
   }
   for(int start=0;start<lines.size();start+=49){
    var page=new PDPage(PDRectangle.A4);doc.addPage(page);
    try(var stream=new PDPageContentStream(doc,page)){
     stream.beginText();stream.setFont(font,10.5f);stream.setLeading(14);stream.newLineAtOffset(54,786);
     for(int j=start;j<Math.min(start+49,lines.size());j++){stream.showText(lines.get(j));stream.newLine();}
     stream.endText();
    }
   }
   doc.save(out);return out.toByteArray();
  }catch(IllegalArgumentException ex){throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"PDF font cannot represent all approved characters; use DOCX");}
  catch(IOException ex){throw new IllegalStateException("PDF generation failed");}
 }
}
