package com.recruitflow.classification;
import com.recruitflow.discovery.JobSourcePort.SourcePost;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;
class EligibilityPolicyTest {
    final EligibilityPolicy policy=new EligibilityPolicy();
    final Instant now=Instant.parse("2026-12-11T03:30:00Z");
    SourcePost p(String title,String desc,Instant published,String country,String region,String contract){
        return new SourcePost("fixture","https://example.invalid/fixture",title,desc,published,country,region,contract);
    }
    void check(SourcePost p,EligibilityPolicy.Status status,String... reasons){
        var result=policy.classify(p,now);assertThat(result.status()).isEqualTo(status);assertThat(result.reasons()).contains(reasons);
    }
    @Test void exactRollingWindowAndInvalidDates(){
        check(p("Java Developer","",now.minus(Duration.ofHours(24)),"US","Dallas","C2C"),EligibilityPolicy.Status.ELIGIBLE,"WITHIN_24H","US_CONFIRMED","JAVA_ROLE","C2C_ACCEPTED");
        check(p("Java Developer","",now,"US","Dallas","C2C"),EligibilityPolicy.Status.ELIGIBLE,"WITHIN_24H");
        check(p("Java Developer","",now.minus(Duration.ofHours(24)).minusSeconds(1),"US","Dallas","C2C"),EligibilityPolicy.Status.REJECTED,"STALE");
        check(p("Java Developer","",now.plusSeconds(1),"US","Dallas","C2C"),EligibilityPolicy.Status.REJECTED,"FUTURE_TIMESTAMP");
        check(p("Java Developer","",null,"US","Dallas","C2C"),EligibilityPolicy.Status.REJECTED,"INVALID_TIMESTAMP");
    }
    @Test void geographyUsesJobEvidenceNotAssumptions(){
        check(p("Java Developer","",now,"IN","Hyderabad","C2C"),EligibilityPolicy.Status.REJECTED,"NON_US");
        check(p("Java Developer","Recruiter in Dallas",now,null,"Remote","C2C"),EligibilityPolicy.Status.REVIEW,"LOCATION_UNKNOWN");
        check(p("Java Developer","",now,null,"US remote","C2C"),EligibilityPolicy.Status.ELIGIBLE,"US_CONFIRMED");
        check(p("Java Developer","",now,"US","Hyderabad, India","C2C"),EligibilityPolicy.Status.REVIEW,"LOCATION_CONFLICT");
    }
    @Test void contractEvidenceAndRoleExclusions(){
        check(p("Senior Java Engineer","",now,"US","Dallas","C2C / W2"),EligibilityPolicy.Status.ELIGIBLE,"C2C_ACCEPTED");
        check(p("Java Developer","",now,"US","Dallas","W2 only"),EligibilityPolicy.Status.REJECTED,"W2_ONLY");
        check(p("Java Developer","",now,"US","Dallas","Full-Time only"),EligibilityPolicy.Status.REJECTED,"FULL_TIME_ONLY");
        check(p("Java Developer","No C2C",now,"US","Dallas","C2C"),EligibilityPolicy.Status.REJECTED,"C2C_EXCLUDED");
        check(p("Java Developer","",now,"US","Dallas","Contract"),EligibilityPolicy.Status.REVIEW,"C2C_UNKNOWN");
        check(p("Java Developer","W2 only",now,"US","Dallas","C2C"),EligibilityPolicy.Status.REVIEW,"CONFLICTING_EVIDENCE");
        check(p("Java QA Engineer","",now,"US","Dallas","C2C"),EligibilityPolicy.Status.REJECTED,"ROLE_MISMATCH");
        check(p("JavaScript Developer","",now,"US","Dallas","C2C"),EligibilityPolicy.Status.REJECTED,"ROLE_MISMATCH");
        check(p("Sales Executive","Java developer",now,"US","Dallas","C2C"),EligibilityPolicy.Status.REJECTED,"SALES_ONLY");
        check(p("Java Developer Hotlist","Available consultants",now,"US","Dallas","Bench"),EligibilityPolicy.Status.REJECTED,"HOTLIST_MARKETING","BENCH_MARKETING");
        check(p("Technical consultant","Java developer mentioned",now,"US","Dallas","C2C"),EligibilityPolicy.Status.REVIEW,"ROLE_UNKNOWN");
    }
}
