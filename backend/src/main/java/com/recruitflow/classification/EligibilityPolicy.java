package com.recruitflow.classification;

import com.recruitflow.discovery.JobSourcePort.SourcePost;
import org.springframework.stereotype.Component;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.regex.Pattern;

@Component
public final class EligibilityPolicy {
    public enum Status { ELIGIBLE, REVIEW, REJECTED }
    public record Decision(Status status,List<String> reasons) {
        public Decision { reasons=List.copyOf(reasons); }
    }
    private static String normalized(String s){
        return s==null?"":s.toLowerCase(Locale.ROOT).replaceAll("[‐‑–—]","-").replaceAll("\\s+"," ").trim();
    }
    private static boolean matches(String s,String regex){return Pattern.compile(regex).matcher(s).find();}
    private static final String C2C="\\b(?:c2c|corp\\s*[- ]?to\\s*[- ]?corp|corporation to corporation)\\b";
    private static final String NEGATIVE_C2C="\\b(?:no|not accepting|not accept|cannot accept|can't accept|do not accept|without)\\s+(?:any\\s+)?(?:c2c|corp\\s*[- ]?to\\s*[- ]?corp)\\b|\\bc2c\\s+(?:not (?:accepted|allowed|supported|available)|prohibited|excluded)\\b";
    public Decision classify(SourcePost post,Instant now){
        Objects.requireNonNull(post);Objects.requireNonNull(now);
        var reasons=new LinkedHashSet<String>();boolean reject=false,review=false;
        Instant published=post.publishedAt();
        if(published==null){reasons.add("INVALID_TIMESTAMP");reject=true;}
        else if(published.isAfter(now)){reasons.add("FUTURE_TIMESTAMP");reject=true;}
        else if(published.isBefore(now.minus(Duration.ofHours(24)))){reasons.add("STALE");reject=true;}
        else reasons.add("WITHIN_24H");

        String country=normalized(post.country()),region=normalized(post.region());
        boolean explicitUs=matches(region,"\\b(?:united states(?: of america)?|u\\.s\\.a\\.?|usa|us remote|remote(?: in| within| -)? (?:the )?us|us only)\\b");
        boolean otherGeo=matches(region,"\\b(?:india|canada|united kingdom|germany|australia|singapore|hyderabad|london, uk|toronto)\\b");
        if(!country.isEmpty()&&!country.equals("us")){
            if(explicitUs){reasons.add("LOCATION_CONFLICT");review=true;}
            else{reasons.add("NON_US");reject=true;}
        }else if(country.equals("us")&&otherGeo){reasons.add("LOCATION_CONFLICT");review=true;}
        else if(country.equals("us")||explicitUs){reasons.add("US_CONFIRMED");}
        else{reasons.add("LOCATION_UNKNOWN");review=true;}

        String title=normalized(post.title()),desc=normalized(post.description()),contract=normalized(post.contractEvidence());
        boolean java=matches(title,"\\bjava\\b");
        boolean developer=matches(title,"\\b(?:developer|development engineer|engineer|programmer|software development|architect)\\b");
        boolean irrelevant=matches(title,"\\b(?:qa|quality assurance|tester|testing|sdet|sales|recruiter|recruitment|talent acquisition|business development)\\b");
        boolean hotlist=matches(title,"\\bhotlist\\b")||matches(desc,"\\b(?:available consultants|consultants available|consultants on (?:the )?bench|our bench|our hotlist|marketing hotlist)\\b");
        boolean bench=matches(contract,"\\bbench\\b")||matches(desc,"\\b(?:bench sales|bench marketing|available consultants|consultants available)\\b");
        if(hotlist){reasons.add("HOTLIST_MARKETING");reject=true;}
        if(bench){reasons.add("BENCH_MARKETING");reject=true;}
        if(matches(title,"\\b(?:sales|business development)\\b")){reasons.add("SALES_ONLY");reject=true;}
        if(irrelevant||(!java&&developer)||matches(title,"\\b(?:qa|python|javascript|react|data analyst|accountant)\\b")&&!java){reasons.add("ROLE_MISMATCH");reject=true;}
        else if(java&&developer){reasons.add("JAVA_ROLE");}
        else {reasons.add("ROLE_UNKNOWN");review=true;}

        boolean positive=matches(contract,C2C);
        boolean negative=matches(contract+" "+desc,NEGATIVE_C2C);
        boolean w2only=matches(contract,"\\b(?:w\\s*-?\\s*2|wage employee)\\s*(?:only|required|exclusive)\\b|^w\\s*-?\\s*2$");
        boolean fullOnly=matches(contract,"\\b(?:full[- ]time|permanent|fte)\\s*(?:only|required|exclusive)\\b|^(?:full[- ]time|permanent|fte)$");
        if(negative){reasons.add("C2C_EXCLUDED");reject=true;}
        if(w2only||fullOnly){
            if(positive&&!negative){reasons.add("CONFLICTING_EVIDENCE");review=true;}
            else{if(w2only)reasons.add("W2_ONLY");if(fullOnly)reasons.add("FULL_TIME_ONLY");reject=true;}
        }else if(positive&&!negative){
            if(matches(desc,"\\b(?:w\\s*-?\\s*2|full[- ]time|permanent)\\s+only\\b")){
                reasons.add("CONFLICTING_EVIDENCE");review=true;
            }else reasons.add("C2C_ACCEPTED");
        }else if(!negative){reasons.add("C2C_UNKNOWN");review=true;}
        if(reject)return new Decision(Status.REJECTED,new ArrayList<>(reasons));
        if(review)return new Decision(Status.REVIEW,new ArrayList<>(reasons));
        return new Decision(Status.ELIGIBLE,new ArrayList<>(reasons));
    }
}
