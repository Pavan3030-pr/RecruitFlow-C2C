package com.recruitflow.discovery;
import com.recruitflow.contacts.ContactEmail;
import java.util.*;
import java.util.regex.Pattern;

/** Only extract expressly designated application mailboxes from owner-authorized text. */
public final class ApplicationContactExtractor {
 private ApplicationContactExtractor(){}
 private static final Pattern APPLICATION=Pattern.compile("(?i)\\b(?:apply|application|applications|send (?:your |the )?(?:resume|cv)|submit (?:your |the )?(?:resume|cv)|resume submissions?)\\b");
 private static final Pattern NEGATIVE=Pattern.compile("(?i)\\b(?:do not|don't|not accepting|no applications|not for applications|no solicitations|opt.out|unsubscribe|privacy|personal email|example)\\b");
 private static final Pattern EMAIL=Pattern.compile("[A-Za-z0-9._%+-]{1,64}@[A-Za-z0-9.-]{1,190}\\.[A-Za-z]{2,24}");
 public static List<JobSourcePort.ApplicationContact> extract(String text){
  if(text==null||text.length()>12000)return List.of();
  Map<String,JobSourcePort.ApplicationContact> result=new LinkedHashMap<>();
  for(String line:text.split("\\R")){
   String instruction=EMAIL.matcher(line).replaceAll("[mailbox]");
   if(!APPLICATION.matcher(instruction).find()||NEGATIVE.matcher(instruction).find())continue;
   var m=EMAIL.matcher(line);while(m.find()&&result.size()<10){
    ContactEmail.canonical(m.group()).filter(e->!e.endsWith(".invalid")&&!e.endsWith("@example.com")&&!e.endsWith("@example.org")&&!e.endsWith("@example.net"))
     .ifPresent(e->result.putIfAbsent(e,new JobSourcePort.ApplicationContact("Application contact",e,"Source-designated application mailbox",true)));
   }
  }return List.copyOf(result.values());
 }
}
