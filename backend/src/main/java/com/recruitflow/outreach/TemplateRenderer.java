package com.recruitflow.outreach;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.regex.Pattern;

public final class TemplateRenderer {
    private TemplateRenderer(){}
    private static final Pattern TOKEN=Pattern.compile("\\{\\{([a-z_]+)\\}\\}");
    private static final Set<String> KEYS=Set.of("role","contact_name","candidate_name","candidate_summary","source_url");
    public static void validateTemplate(String subject,String body){
        validate(subject,body,false);
        for(String s:List.of(subject,body)){
            var m=TOKEN.matcher(s);
            while(m.find())if(!KEYS.contains(m.group(1)))bad("Unknown template placeholder");
            String remainder=TOKEN.matcher(s).replaceAll("");
            if(remainder.contains("{{")||remainder.contains("}}"))bad("Malformed template placeholder");
        }
    }
    public static String render(String value,Map<String,String> values){
        var m=TOKEN.matcher(value);
        String result=m.replaceAll(match->{
            String replacement=values.get(match.group(1));
            if(replacement==null||replacement.isBlank())bad("Missing template value");
            return java.util.regex.Matcher.quoteReplacement(replacement);
        });
        if(result.contains("{{")||result.contains("}}"))bad("Unresolved template placeholder");
        return result;
    }
    public static String withJobHook(String body,List<String> technologies){
        if(technologies==null||technologies.isEmpty())return body;
        String hook="Job requirements identified: "+String.join(", ",technologies.stream().distinct().limit(3).toList())+".";
        return body.length()+hook.length()+2<=12000?body+"\n\n"+hook:body;
    }
    public static void validate(String subject,String body,boolean rendered){
        if(subject==null||subject.isBlank()||subject.length()>250||subject.chars().anyMatch(Character::isISOControl))bad("Invalid subject");
        if(body==null||body.isBlank()||body.length()>12000||body.chars().anyMatch(c->Character.isISOControl(c)&&c!=10&&c!=13&&c!=9))bad("Invalid body");
        if(rendered&&(subject.contains("{{")||subject.contains("}}")||body.contains("{{")||body.contains("}}")))bad("Unresolved placeholders");
    }
    private static void bad(String reason){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,reason);}
    public static String hash(String... fields){
        try{
            var digest=MessageDigest.getInstance("SHA-256");
            for(String field:fields){
                byte[] bytes=Objects.requireNonNull(field).getBytes(StandardCharsets.UTF_8);
                digest.update(java.nio.ByteBuffer.allocate(4).putInt(bytes.length).array());
                digest.update(bytes);
            }
            return HexFormat.of().formatHex(digest.digest());
        }catch(java.security.NoSuchAlgorithmException ex){throw new IllegalStateException(ex);}
    }
}
