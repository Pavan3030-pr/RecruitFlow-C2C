package com.recruitflow.discovery;

import org.springframework.stereotype.Component;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;

@Component
public final class DemoJobSource implements JobSourcePort {
    public String source(){return "DEMO";}
    private SourcePost post(String id,String title,String body,Instant time,String country,String region,String contract){
        String externalId=id+"-"+(time==null?"undated":time.toString().substring(0,10));
        List<ApplicationContact> contacts=switch(id){
            case "DEMO-001" -> List.of(new ApplicationContact("Demo Recruiting","Recruiting@example.invalid","Application contact",true));
            case "DEMO-002" -> List.of(new ApplicationContact("Demo Recruiting","recruiting@example.invalid","Application contact",true));
            case "DEMO-003" -> List.of(new ApplicationContact("Demo Staffing","staffing@example.invalid","Application contact",true));
            case "DEMO-008" -> List.of(new ApplicationContact("Demo Contact","contact@example.invalid","Application contact",false));
            case "DEMO-010" -> List.of(new ApplicationContact("Invalid fixture","not-an-email","Application contact",true));
            default -> List.of();
        };
        return new SourcePost(externalId,"https://example.invalid/recruitflow/"+externalId,title,body,time,country,region,contract,contacts);
    }
    public List<SourcePost> search(String keyword,int limit,Instant now){
        // Fixed synthetic publication times within each UTC day, never actual LinkedIn posts.
        Instant day=now.truncatedTo(ChronoUnit.DAYS);
        var posts=List.of(
            post("DEMO-001","Java Developer","Synthetic Java Spring Boot C2C opportunity; application contact reviewed in a later milestone.",day,"US","Dallas, TX","C2C"),
            post("DEMO-002","Java Developer","Synthetic Java development role accepting C2C and W2.",day,"US","US remote","C2C / W2"),
            post("DEMO-003","Java Developer","Synthetic W2 only opportunity.",day.minusSeconds(10800),"US","Chicago, IL","W2 only"),
            post("DEMO-004","Java Developer","Synthetic Full-Time permanent role.",day.minusSeconds(14400),"US","Austin, TX","Full-Time only"),
            post("DEMO-005","Java Developer Hotlist","Synthetic Bench Sales marketing Hotlist. Available consultants; not a hiring post.",day.minusSeconds(18000),"US","New York, NY","Bench"),
            post("DEMO-006","Java Developer","Synthetic C2C position outside the United States.",day.minusSeconds(21600),"IN","Hyderabad","C2C"),
            post("DEMO-007","QA Engineer","Synthetic QA C2C hiring position.",day.minusSeconds(25200),"US","Boston, MA","C2C"),
            post("DEMO-008","Java Developer","Synthetic C2C position with unspecified remote location.",day,null,"Remote","C2C"),
            post("DEMO-009","Java Developer","Synthetic stale C2C opportunity.",day.minusSeconds(108000),"US","Seattle, WA","C2C"),
            post("DEMO-010","Java Developer","Synthetic C2C record without publication time.",null,"US","Miami, FL","C2C"),
            post("DEMO-011","Sales Executive","Synthetic staffing Sales position, W2.",day.minusSeconds(3200),"US","Denver, CO","W2"),
            post("DEMO-012","Java Developer","Synthetic future-dated C2C record for validation.",day.plusSeconds(172800),"US","Phoenix, AZ","C2C"));
        String q=keyword.toLowerCase(Locale.ROOT);
        return posts.stream().filter(p->(p.title()+" "+p.description()+" "+p.contractEvidence()).toLowerCase(Locale.ROOT).contains(q)).limit(limit).toList();
    }
}
