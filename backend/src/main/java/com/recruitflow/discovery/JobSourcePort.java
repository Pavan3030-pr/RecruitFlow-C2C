package com.recruitflow.discovery;

import java.time.Instant;
import java.util.List;

public interface JobSourcePort {
    String source();
    List<SourcePost> search(String keyword,int limit,Instant now);
    record SourcePost(String externalId,String sourceUrl,String title,String description,
                      Instant publishedAt,String country,String region,String contractEvidence,List<ApplicationContact> applicationContacts) {
        public SourcePost(String externalId,String sourceUrl,String title,String description,
                          Instant publishedAt,String country,String region,String contractEvidence) {
            this(externalId,sourceUrl,title,description,publishedAt,country,region,contractEvidence,List.of());
        }
    }
    /** Contact supplied by the authorized source for this exact job, not inferred from a profile. */
    record ApplicationContact(String name,String email,String role,boolean applicationUsePermitted) {}
}
