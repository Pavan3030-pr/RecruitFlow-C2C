package com.recruitflow.classification;

import com.recruitflow.discovery.JobSourcePort.SourcePost;
import org.springframework.stereotype.Component;
import java.text.Normalizer;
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
        return s==null?"":Normalizer.normalize(s,Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
            .replaceAll("[‐‑–—]","-").replace('’','\'').replaceAll("[\\p{Z}\\s]+"," ").trim();
    }
    private static final String C2C_TERM="(?:c\\s*[- ]?2\\s*[- ]?c|corp\\s*[- ]?to\\s*[- ]?corp|corporation to corporation)";
    private static final Pattern C2C=Pattern.compile("\\b"+C2C_TERM+"\\b");
    private static final Pattern NEGATIVE_C2C=Pattern.compile("\\b(?:no|not accepting|not accept|cannot accept|can't accept|do not accept|does not accept|don't accept|without|not open to)\\s+(?:any\\s+)?"+C2C_TERM+"\\b|\\b"+C2C_TERM+"\\s+(?:(?:is|are|will be|will)\\s+)?(?:not\\s+(?:be\\s+)?(?:accepted|allowed|supported|available|permitted|considered)|prohibited|excluded|ineligible)\\b|\\b"+C2C_TERM+"\\s+(?:won't|cannot|can't)\\s+be\\s+(?:accepted|allowed|considered)\\b");
    private static final Pattern AMBIGUOUS_C2C=Pattern.compile("\\b"+C2C_TERM+"\\s*(?:\\?|(?:is\\s+)?(?:tbd|uncertain|pending|subject to approval|not confirmed|not preferred|to be confirmed|case by case|maybe))\\b|\\b(?:maybe|possible|potential|considering|may accept|might accept)\\s+"+C2C_TERM+"\\b|\\b"+C2C_TERM+"\\s*\\?");
    private static final Pattern POSITIVE_TEXT=Pattern.compile("\\b"+C2C_TERM+"\\s+(?:(?:is|are)\\s+)?(?:accepted|allowed|welcome|permitted|supported|eligible)\\b|\\b(?:accepting|accepts|accept|open to)\\s+"+C2C_TERM+"\\b");
    private static final Pattern W2_ONLY=Pattern.compile("\\b(?:w\\s*-?\\s*2|wage employee)\\s*(?:only|required|exclusive|mandatory)\\b|\\b(?:only|must be on)\\s+w\\s*-?\\s*2\\b|^w\\s*-?\\s*2$");
    private static final Pattern FULL_ONLY=Pattern.compile("\\b(?:full[- ]time|permanent|fte)\\s*(?:only|required|exclusive|mandatory)\\b|\\b(?:only|must be)\\s+(?:full[- ]time|permanent|fte)\\b|^(?:full[- ]time|permanent|fte)$");
    private static final Pattern EXPLICIT_US=Pattern.compile("\\b(?:united states(?: of america)?|u\\.s\\.a\\.?|usa|us remote|remote(?: in| within| -)? (?:the )?us|us only)\\b|^(?:us|u\\.s\\.)$");
    private static final Pattern NON_US=Pattern.compile("\\b(?:india|canada|united kingdom|germany|australia|singapore|hyderabad|london, uk|toronto|mexico|france|china|japan|brazil|philippines|pakistan|dubai|uae)\\b");
    private static final Pattern LOCATION_NEGATION=Pattern.compile("\\b(?:outside|not in|excluding|except)\\s+(?:the\\s+)?(?:us|u\\.s\\.|usa|united states)\\b");
    private static final Pattern JAVA=Pattern.compile("\\bjava\\b");
    private static final Pattern DEVELOPER=Pattern.compile("\\b(?:developer|development engineer|engineer|programmer|software development|architect)\\b");
    private static final Pattern IRRELEVANT=Pattern.compile("\\b(?:qa|quality assurance|tester|testing|sdet|sales|recruiter|recruitment|talent acquisition|business development|support engineer|administrator|trainer|devops|site reliability|sre|salesforce|business analyst|data scientist|data engineer|security engineer)\\b");
    private static final Pattern OTHER_ROLE=Pattern.compile("\\b(?:qa|python|javascript|react|data analyst|accountant)\\b");
    private static final Pattern MULTI_ROLE=Pattern.compile("\\b(?:python|javascript|qa|sdet|sales|recruiter)\\b");
    private static final Pattern HOTLIST=Pattern.compile("\\b(?:available consultants|consultants available|consultants on (?:the )?bench|our bench|our hotlist|marketing hotlist)\\b");
    private static final Pattern BENCH=Pattern.compile("\\b(?:bench sales|bench marketing|available consultants|consultants available|on my bench|on our bench|candidate available|marketing my consultant|marketing our consultants)\\b");
    private static final Pattern SALES=Pattern.compile("\\b(?:sales|business development)\\b");
    private static final Pattern HOTLIST_TITLE=Pattern.compile("\\bhotlist\\b");
    private static final Pattern BENCH_CONTRACT=Pattern.compile("\\bbench\\b");
    private static boolean has(Pattern p,String s){return p.matcher(s).find();}

    public Decision classify(SourcePost post,Instant now){
        Objects.requireNonNull(post);Objects.requireNonNull(now);
        var reasons=new LinkedHashSet<String>();boolean reject=false,review=false;
        Instant published=post.publishedAt();
        if(published==null){reasons.add("INVALID_TIMESTAMP");reject=true;}
        else if(published.isAfter(now)){reasons.add("FUTURE_TIMESTAMP");reject=true;}
        else if(published.isBefore(now.minus(Duration.ofHours(24)))){reasons.add("STALE");reject=true;}
        else reasons.add("WITHIN_24H");

        String country=normalized(post.country()),region=normalized(post.region());
        boolean explicitUs=has(EXPLICIT_US,region),otherGeo=has(NON_US,region),negativeUs=has(LOCATION_NEGATION,region);
        if(!country.isEmpty()&&!country.equals("us")){
            if(explicitUs&&!negativeUs){reasons.add("LOCATION_CONFLICT");review=true;}
            else{reasons.add("NON_US");reject=true;}
        }else if((country.equals("us")||explicitUs)&&(otherGeo||negativeUs)){
            reasons.add("LOCATION_CONFLICT");review=true;
        }else if(negativeUs||otherGeo){reasons.add("NON_US");reject=true;}
        else if(country.equals("us")||explicitUs){reasons.add("US_CONFIRMED");}
        else{reasons.add("LOCATION_UNKNOWN");review=true;}

        String title=normalized(post.title()),desc=normalized(post.description()),contract=normalized(post.contractEvidence());
        boolean java=has(JAVA,title),developer=has(DEVELOPER,title),irrelevant=has(IRRELEVANT,title);
        boolean hotlist=has(HOTLIST_TITLE,title)||has(HOTLIST,desc);
        boolean bench=has(BENCH_CONTRACT,contract)||has(BENCH,desc);
        if(hotlist){reasons.add("HOTLIST_MARKETING");reject=true;}
        if(bench){reasons.add("BENCH_MARKETING");reject=true;}
        if(has(SALES,title)){reasons.add("SALES_ONLY");reject=true;}
        if(irrelevant||(!java&&developer)||(!java&&has(OTHER_ROLE,title))){reasons.add("ROLE_MISMATCH");reject=true;}
        else if(java&&developer){
            if(has(MULTI_ROLE,title)){reasons.add("ROLE_UNKNOWN");reasons.add("CONFLICTING_EVIDENCE");review=true;}
            else reasons.add("JAVA_ROLE");
        }else {reasons.add("ROLE_UNKNOWN");review=true;}

        boolean positive=has(C2C,contract)||has(POSITIVE_TEXT,desc);
        boolean negative=has(NEGATIVE_C2C,contract)||has(NEGATIVE_C2C,desc);
        boolean uncertain=has(AMBIGUOUS_C2C,contract)||has(AMBIGUOUS_C2C,desc);
        boolean w2only=has(W2_ONLY,contract)||has(W2_ONLY,desc);
        boolean fullOnly=has(FULL_ONLY,contract)||has(FULL_ONLY,desc);
        if(negative){reasons.add("C2C_EXCLUDED");reject=true;}
        if(w2only||fullOnly){
            if(w2only)reasons.add("W2_ONLY");
            if(fullOnly)reasons.add("FULL_TIME_ONLY");
            if(positive&&!negative){reasons.add("CONFLICTING_EVIDENCE");review=true;}
            else reject=true;
        }else if(positive&&!negative&&!uncertain) reasons.add("C2C_ACCEPTED");
        else if(!negative){reasons.add("C2C_UNKNOWN");review=true;}
        if(reject)return new Decision(Status.REJECTED,new ArrayList<>(reasons));
        if(review)return new Decision(Status.REVIEW,new ArrayList<>(reasons));
        return new Decision(Status.ELIGIBLE,new ArrayList<>(reasons));
    }
}
