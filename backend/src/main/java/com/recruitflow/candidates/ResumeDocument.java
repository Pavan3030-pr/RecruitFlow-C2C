package com.recruitflow.candidates;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.zip.*;

/** Create an editable new document from the exact approved text. No original-layout preservation claim. */
public final class ResumeDocument {
 private ResumeDocument(){}
 static String xml(String value){
  var out=new StringBuilder();
  value.codePoints().forEach(cp->{
   if(cp==9||cp==10||cp==13||(cp>=32&&cp<=0xD7FF)||(cp>=0xE000&&cp<=0xFFFD)||(cp>=0x10000&&cp<=0x10FFFF)){
    switch(cp){case '&'->out.append("&amp;");case '<'->out.append("&lt;");case '>'->out.append("&gt;");default->out.appendCodePoint(cp);}
   }
  });return out.toString();
 }
 static void entry(ZipOutputStream zip,String name,String value)throws IOException{zip.putNextEntry(new ZipEntry(name));zip.write(value.getBytes(StandardCharsets.UTF_8));zip.closeEntry();}
 public static byte[] docx(String text){
  if(text==null||text.length()>30000)throw new IllegalArgumentException("Invalid approved text");
  try{
   var buffer=new ByteArrayOutputStream();
   try(var zip=new ZipOutputStream(buffer)){
    entry(zip,"[Content_Types].xml","<?xml version=\"1.0\" encoding=\"UTF-8\"?><Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/></Types>");
    entry(zip,"_rels/.rels","<?xml version=\"1.0\" encoding=\"UTF-8\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/></Relationships>");
    var doc=new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?><w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:body>");
    for(String line:text.split("\\R",-1))doc.append("<w:p><w:pPr><w:spacing w:after=\"90\"/></w:pPr><w:r><w:rPr><w:rFonts w:ascii=\"Calibri\" w:hAnsi=\"Calibri\"/><w:sz w:val=\"22\"/></w:rPr><w:t xml:space=\"preserve\">").append(xml(line)).append("</w:t></w:r></w:p>");
    doc.append("<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/><w:pgMar w:top=\"1080\" w:right=\"1080\" w:bottom=\"1080\" w:left=\"1080\"/></w:sectPr></w:body></w:document>");
    entry(zip,"word/document.xml",doc.toString());
   }return buffer.toByteArray();
  }catch(IOException e){throw new IllegalStateException("Document generation failed");}
 }
}
