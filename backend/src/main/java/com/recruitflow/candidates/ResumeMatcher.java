package com.recruitflow.candidates;

import java.util.*;
import java.util.regex.Pattern;

/** Explainable skill evidence overlap, not an ATS prediction or generative AI model. */
public final class ResumeMatcher {
    private ResumeMatcher(){}
    public static final String VERSION="keyword-evidence-v2";
    private static final List<String> SKILLS=List.of("Java","Spring Boot","Spring","REST APIs","SQL","PostgreSQL","MySQL","Docker","Kubernetes","AWS","Azure","GCP","Python","JavaScript","TypeScript","React","Git","JUnit","Mockito","Kafka","Redis","Hibernate","JPA","Maven","Microservices","Spring MVC","Spring Security","Spring Data JPA","JDBC","Servlets","JSP","Java EE","Jakarta EE","Gradle","GitHub Actions","Jenkins","GitLab CI","Linux","Unix","Bash","Terraform","Ansible","Helm","OpenShift","Amazon EC2","Amazon S3","AWS Lambda","Apache Camel","RabbitMQ","ActiveMQ","MongoDB","Oracle","PL/SQL","SQL Server","Elasticsearch","GraphQL","gRPC","SOAP","XML","JSON","OAuth 2.0","JWT","OpenAPI","Swagger","Prometheus","Grafana","JUnit 5","TestNG","Selenium","Cucumber","SonarQube","Log4j","SLF4J","Apache Tomcat","WebLogic","WildFly","Angular","HTML","CSS","Node.js");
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
    public static List<String> requiredTechnologies(String text){
        return text==null?List.of():SKILLS.stream().filter(s->PATTERNS.get(s).matcher(text).find()).toList();
    }
    static String introduction(String original,List<String> skills){
        String prefix=skills.isEmpty()?"Relevant declared skills: none identified":"Relevant declared skills: "+String.join(", ",skills);
        record Highlight(String line,int score,int index){}
        List<Highlight> found=new ArrayList<>();
        String[] lines=original.split("\\R",-1);
        for(int i=0;i<lines.length;i++){
            String line=lines[i].strip();
            if(line.length()<20||line.length()>240||negated(line)||affirmative(line))continue;
            if(!Pattern.compile("(?i)^[•*-]?\\s*(?:built|developed|implemented|designed|maintained|integrated|deployed|optimized|tested|created|delivered|migrated|automated|engineered)\\b").matcher(line).find())continue;
            if(Pattern.compile("(?i)\\b(?:email|phone|address|contact)\\s*:|@|https?://").matcher(line).find())continue;
            int score=0;
            for(int k=0;k<skills.size();k++)if(PATTERNS.get(skills.get(k)).matcher(line).find())score+=skills.size()-k;
            if(score>0)found.add(new Highlight(line,score,i));
        }
        var highlights=found.stream().sorted(Comparator.comparingInt(Highlight::score).reversed().thenComparingInt(Highlight::index)).map(Highlight::line).distinct().limit(3).toList();
        if(!highlights.isEmpty())prefix+="\nRelevant original experience:\n"+String.join("\n",highlights);
        return prefix+"\n\n"+original;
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
        return new Match(List.copyOf(required),List.copyOf(matched),List.copyOf(missing),introduction(original,matched.stream().map(Evidence::skill).toList()));
    }
}
