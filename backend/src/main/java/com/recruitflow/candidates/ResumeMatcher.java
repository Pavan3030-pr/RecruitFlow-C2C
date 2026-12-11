package com.recruitflow.candidates;

import java.util.*;
import java.util.regex.Pattern;

/** Explainable skill evidence overlap, not an ATS prediction or generative AI model. */
public final class ResumeMatcher {
    private ResumeMatcher(){}
    public static final String VERSION="keyword-evidence-v1";
    private static final List<String> SKILLS=List.of("Java","Spring Boot","Spring","REST APIs","SQL","PostgreSQL","MySQL","Docker","Kubernetes","AWS","Azure","GCP","Python","JavaScript","TypeScript","React","Git","JUnit","Mockito","Kafka","Redis","Hibernate","JPA","Maven","Microservices");
    private static final Map<String,Pattern> PATTERNS=patterns();
    private static Map<String,Pattern> patterns(){
        Map<String,Pattern> result=new LinkedHashMap<>();
        for(String skill:SKILLS)result.put(skill,Pattern.compile("(?i)(?<![\\p{L}\\p{N}_])"+Pattern.quote(skill)+"(?![\\p{L}\\p{N}_])"));
        result.put("REST APIs",Pattern.compile("(?i)\\bREST(?:ful)?\\s+APIs?\\b"));
        return Map.copyOf(result);
    }
    public record Evidence(String skill,int line,String excerpt){}
    public record Match(List<String> required,List<Evidence> matched,List<String> missing,String output){
        public Integer score(){return required.isEmpty()?null:(int)Math.round(100.0*matched.size()/required.size());}
    }
    private static boolean affirmative(String line){
        // Only explicit skill-list declarations are trusted, not experience prose or aspirations.
        return line.stripLeading().toLowerCase(Locale.ROOT).startsWith("skills:");
    }
    private static boolean negated(String line){
        return Pattern.compile("(?i)\\b(?:no|not|without|learning|beginner|aspiring|want|plan|familiarizing|unfamiliar|lack|limited|studying)\\b|\\?").matcher(line).find();
    }
    public static Match match(String job,String original){
        List<String> required=new ArrayList<>(),missing=new ArrayList<>();List<Evidence> matched=new ArrayList<>();
        String[] lines=original.split("\\R",-1);
        for(String skill:SKILLS){
            Pattern pattern=PATTERNS.get(skill);
            if(!pattern.matcher(job).find())continue;
            required.add(skill);
            boolean negative=false; Evidence evidence=null;
            for(int i=0;i<lines.length;i++){
                String line=lines[i];
                if(!pattern.matcher(line).find())continue;
                if(negated(line)){negative=true;continue;}
                if(evidence==null&&affirmative(line)){
                    // Exact comma/semicolon-separated declaration, not an inferred skill.
                    String declaration=line.stripLeading().substring("skills:".length()).trim();
                    for(String entry:declaration.split("[,;]"))if(pattern.matcher(entry.trim()).matches()){
                        evidence=new Evidence(skill,i+1,line);break;
                    }
                }
            }
            if(evidence!=null&&!negative)matched.add(evidence);else missing.add(skill);
        }
        // Preserve the original body verbatim; highlight only exact evidenced skills separately.
        String prefix=matched.isEmpty()?"Relevant declared skills: none identified\n\n":"Relevant declared skills: "+String.join(", ",matched.stream().map(Evidence::skill).toList())+"\n\n";
        return new Match(List.copyOf(required),List.copyOf(matched),List.copyOf(missing),prefix+original);
    }
}
