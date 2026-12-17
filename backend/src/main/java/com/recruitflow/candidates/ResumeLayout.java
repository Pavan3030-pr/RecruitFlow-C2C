package com.recruitflow.candidates;

import com.recruitflow.outreach.TemplateRenderer;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.*;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.w3c.dom.*;
import org.xml.sax.helpers.DefaultHandler;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.Semaphore;
import java.util.zip.*;

/** Static synthetic documents only. The binary is never persisted; an exact source digest binds the export. */
public final class ResumeLayout {
    private ResumeLayout(){}
    public static final int MAX_SOURCE_BYTES=1024*1024;
    private static final int MAX_EXPANDED=12*1024*1024, MAX_ENTRIES=160, MAX_TEXT=20000, MAX_PDF_PAGES=12;
    private static final Semaphore PARSERS=new Semaphore(2);
    private static final String W="http://schemas.openxmlformats.org/wordprocessingml/2006/main";
    private static final String REL="http://schemas.openxmlformats.org/package/2006/relationships";
    public record Source(String format,byte[] bytes){}
    public record Export(String format,byte[] bytes){}
    private static ResponseStatusException invalid(){return new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"Unsupported or unsafe resume document");}
    public static Source decode(String format,String data){
        if(!Set.of("docx","pdf").contains(format==null?"":format)||data==null||data.length()>((MAX_SOURCE_BYTES+2)/3)*4)throw invalid();
        try{
            byte[] bytes=Base64.getDecoder().decode(data);
            if(bytes.length==0||bytes.length>MAX_SOURCE_BYTES)throw invalid();
            return new Source(format,bytes);
        }catch(IllegalArgumentException e){throw invalid();}
    }
    static String hash(String text,Source source){
        try{return TemplateRenderer.hash("layout-v1",text,source.format(),HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(source.bytes())));}
        catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    private static <T> T bounded(java.util.concurrent.Callable<T> task){
        if(!PARSERS.tryAcquire())throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"Document parser is busy");
        try{return task.call();}
        catch(ResponseStatusException e){throw e;}
        catch(Exception e){throw invalid();}
        finally{PARSERS.release();}
    }
    static String text(Source source){
        return bounded(()->{
            String value;
            if("docx".equals(source.format()))value=docxText(unpack(source.bytes()).document());
            else try(var pdf=pdf(source.bytes())){value=new PDFTextStripper().getText(pdf);}
            value=value.replace("\r\n","\n").replace('\r','\n').strip();
            if(value.isBlank()||value.length()>MAX_TEXT||value.chars().anyMatch(c->Character.isISOControl(c)&&c!=9&&c!=10))throw invalid();
            return value;
        });
    }
    static Export append(Source source,String original,String approved){
        if(!approved.endsWith(original))throw new ResponseStatusException(HttpStatus.CONFLICT,"Approved text is not bound to the original resume");
        String evidence=approved.substring(0,approved.length()-original.length()).stripTrailing();
        if(evidence.isBlank()||evidence.length()>8000)throw invalid();
        return bounded(()->new Export(source.format(),"docx".equals(source.format())?appendDocx(source.bytes(),evidence):appendPdf(source.bytes(),evidence)));
    }
    private record Docx(LinkedHashMap<String,byte[]> entries,Document document){}
    private static Document parse(byte[] bytes)throws Exception{
        var f=DocumentBuilderFactory.newInstance();
        f.setNamespaceAware(true); f.setXIncludeAware(false); f.setExpandEntityReferences(false);
        f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING,true);
        f.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);
        f.setFeature("http://xml.org/sax/features/external-general-entities",false);
        f.setFeature("http://xml.org/sax/features/external-parameter-entities",false);
        f.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD,""); f.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA,"");
        f.setAttribute("http://www.oracle.com/xml/jaxp/properties/maxElementDepth","80");
        var b=f.newDocumentBuilder();b.setErrorHandler(new DefaultHandler());
        return b.parse(new ByteArrayInputStream(bytes));
    }
    private static Docx unpack(byte[] source)throws Exception{
        var entries=new LinkedHashMap<String,byte[]>();var names=new HashSet<String>();int expanded=0,count=0;
        try(var zip=new ZipInputStream(new ByteArrayInputStream(source))){
            for(ZipEntry e;(e=zip.getNextEntry())!=null;){
                String n=e.getName(),lower=n.toLowerCase(Locale.ROOT);
                if(++count>MAX_ENTRIES||n.isBlank()||n.startsWith("/")||n.contains("\\")||n.contains(":")||Arrays.asList(n.split("/")).contains("..")||!names.add(lower)
                    ||lower.contains("vbaproject")||lower.contains("activex")||lower.contains("embeddings/")||lower.contains("customui")||lower.startsWith("_xmlsignatures/"))throw invalid();
                if(e.isDirectory())continue;
                byte[] data=zip.readNBytes(MAX_EXPANDED-expanded+1);
                expanded+=data.length;if(expanded>MAX_EXPANDED)throw invalid();
                entries.put(n,data);
                if(lower.endsWith(".rels")){
                    var relationshipDocument=parse(data);
                    if(!REL.equals(relationshipDocument.getDocumentElement().getNamespaceURI())||!"Relationships".equals(relationshipDocument.getDocumentElement().getLocalName()))throw invalid();
                    var relationships=relationshipDocument.getElementsByTagNameNS(REL,"Relationship");
                    for(int i=0;i<relationships.getLength();i++){
                        Element rel=(Element)relationships.item(i);
                        if("External".equalsIgnoreCase(rel.getAttribute("TargetMode"))){
                            String type=rel.getAttribute("Type"),target=rel.getAttribute("Target").toLowerCase(Locale.ROOT);
                            if(!type.endsWith("/hyperlink")||!(target.startsWith("https://")||target.startsWith("http://")||target.startsWith("mailto:")))throw invalid();
                        }else if(rel.getAttribute("Target").contains(":")||rel.getAttribute("Target").startsWith("//")||rel.getAttribute("Target").contains("\\"))throw invalid();
                    }
                }else if(lower.startsWith("word/")&&lower.endsWith(".xml")){
                    var part=parse(data);
                    for(String tag:List.of("altChunk","object","instrText","fldSimple","attachedTemplate","control"))
                        if(part.getElementsByTagNameNS(W,tag).getLength()!=0)throw invalid();
                }
            }
        }
        byte[] types=entries.get("[Content_Types].xml"),xml=entries.get("word/document.xml");
        if(types==null||xml==null||!entries.containsKey("_rels/.rels"))throw invalid();
        var contentTypes=parse(types).getElementsByTagNameNS("*","Override");boolean main=false;
        for(int i=0;i<contentTypes.getLength();i++){
            Element t=(Element)contentTypes.item(i);String type=t.getAttribute("ContentType");
            if("/word/document.xml".equals(t.getAttribute("PartName")))main="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml".equals(type);
            if(type.toLowerCase(Locale.ROOT).contains("macroenabled"))throw invalid();
        }
        if(!main)throw invalid();
        Document doc=parse(xml);
        if(!W.equals(doc.getDocumentElement().getNamespaceURI())||!"document".equals(doc.getDocumentElement().getLocalName())||doc.getElementsByTagNameNS(W,"body").getLength()!=1)throw invalid();
        // Tracked changes/fields/embedded content can disguise extracted text; reject rather than misrepresent.
        for(String tag:List.of("altChunk","object","ins","del","moveFrom","moveTo","instrText","fldSimple"))
            if(doc.getElementsByTagNameNS(W,tag).getLength()!=0)throw invalid();
        return new Docx(entries,doc);
    }
    private static String docxText(Document doc){
        var paragraphs=doc.getElementsByTagNameNS(W,"p");var result=new StringBuilder();
        for(int i=0;i<paragraphs.getLength();i++){
            var p=paragraphs.item(i);var line=new StringBuilder();extract(p,p,line);
            result.append(line).append('\n');if(result.length()>MAX_TEXT+1)throw invalid();
        }
        return result.toString();
    }
    private static void extract(Node node,Node paragraph,StringBuilder value){
        if(node!=paragraph&&W.equals(node.getNamespaceURI())&&"p".equals(node.getLocalName()))return;
        if(W.equals(node.getNamespaceURI())){
            if("t".equals(node.getLocalName())){value.append(node.getTextContent());return;}
            if("tab".equals(node.getLocalName())){value.append('\t');return;}
            if("br".equals(node.getLocalName())||"cr".equals(node.getLocalName())){value.append('\n');return;}
        }
        for(Node n=node.getFirstChild();n!=null;n=n.getNextSibling())extract(n,paragraph,value);
    }
    private static Element w(Document doc,String name){return doc.createElementNS(W,"w:"+name);}
    private static void paragraph(Document doc,Node body,Node before,String text,boolean heading){
        var p=w(doc,"p");
        if(heading){var pr=w(doc,"pPr");pr.appendChild(w(doc,"pageBreakBefore"));p.appendChild(pr);}
        var r=w(doc,"r");
        if(heading){var pr=w(doc,"rPr");pr.appendChild(w(doc,"b"));r.appendChild(pr);}
        var t=w(doc,"t");t.setAttributeNS(XMLConstants.XML_NS_URI,"xml:space","preserve");t.setTextContent(text);r.appendChild(t);p.appendChild(r);
        body.insertBefore(p,before);
    }
    private static byte[] appendDocx(byte[] bytes,String evidence)throws Exception{
        var source=unpack(bytes);var doc=source.document();var body=doc.getElementsByTagNameNS(W,"body").item(0);
        Node section=null;
        for(Node n=body.getFirstChild();n!=null;n=n.getNextSibling())if(W.equals(n.getNamespaceURI())&&"sectPr".equals(n.getLocalName())){section=n;break;}
        paragraph(doc,body,section,"Job-specific evidence",true);
        for(String line:evidence.split("\\R",-1))paragraph(doc,body,section,line,false);
        var xml=new ByteArrayOutputStream();var f=TransformerFactory.newInstance();
        f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING,true);f.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD,"");f.setAttribute(XMLConstants.ACCESS_EXTERNAL_STYLESHEET,"");
        f.newTransformer().transform(new DOMSource(doc),new StreamResult(xml));source.entries().put("word/document.xml",xml.toByteArray());
        var out=new ByteArrayOutputStream();
        try(var zip=new ZipOutputStream(out)){for(var e:source.entries().entrySet()){zip.putNextEntry(new ZipEntry(e.getKey()));zip.write(e.getValue());zip.closeEntry();}}
        return out.toByteArray();
    }
    private static PDDocument pdf(byte[] bytes)throws IOException{
        if(bytes.length<5||!new String(bytes,0,5,StandardCharsets.US_ASCII).equals("%PDF-"))throw invalid();
        PDDocument doc=Loader.loadPDF(bytes);
        try{
            if(doc.isEncrypted()||doc.getNumberOfPages()<1||doc.getNumberOfPages()>MAX_PDF_PAGES)throw invalid();
            // Reject active content and bound the decoded-stream inventory before text extraction.
            inspect(doc.getDocumentCatalog().getCOSObject(),Collections.newSetFromMap(new IdentityHashMap<>()),new int[]{0,0},0);
            return doc;
        }catch(IOException|RuntimeException e){doc.close();throw e;}
    }
    private static final Set<String> UNSAFE_PDF_KEYS=Set.of("AA","OpenAction","AcroForm","EmbeddedFiles","JavaScript","XFA","RichMediaContent","RichMediaSettings","EF","JS","Launch","SubmitForm","ImportData");
    private static void inspect(COSBase value,Set<COSBase> seen,int[] budget,int depth)throws IOException{
        if(value==null||!seen.add(value))return;
        if(depth>70||++budget[0]>25000)throw invalid();
        if(value instanceof COSObject ref){inspect(ref.getObject(),seen,budget,depth+1);return;}
        if(value instanceof COSArray array){for(int i=0;i<array.size();i++)inspect(array.get(i),seen,budget,depth+1);return;}
        if(value instanceof COSDictionary dict){
            for(COSName key:dict.keySet()){
                if(UNSAFE_PDF_KEYS.contains(key.getName()))throw invalid();
                inspect(dict.getItem(key),seen,budget,depth+1);
            }
            String action=dict.getNameAsString(COSName.S);
            if("URI".equals(action)){String uri=dict.getString(COSName.URI);if(uri==null||!uri.toLowerCase(Locale.ROOT).matches("(?s)(?:https?://|mailto:).*"))throw invalid();}
            if(action!=null&&Set.of("JavaScript","Launch","SubmitForm","ImportData","GoToR","GoToE","Rendition","Movie","Sound","Hide","Named","SetOCGState","Trans","Thread").contains(action))throw invalid();
            if(dict instanceof COSStream stream){
                try(var input=stream.createInputStream()){
                    byte[] block=new byte[8192];for(int n;(n=input.read(block))!=-1;){budget[1]+=n;if(budget[1]>MAX_EXPANDED)throw invalid();}
                }
            }
        }
    }
    private static byte[] appendPdf(byte[] bytes,String evidence)throws IOException{
        try(var original=pdf(bytes);var annex=Loader.loadPDF(ResumePdf.render("Job-specific evidence\n\n"+evidence));var out=new ByteArrayOutputStream()){
            for(var p:annex.getPages())original.importPage(p);
            original.save(out);return out.toByteArray();
        }
    }
}
