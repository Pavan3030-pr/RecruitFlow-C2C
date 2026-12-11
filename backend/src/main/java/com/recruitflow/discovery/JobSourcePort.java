package com.recruitflow.discovery;

import java.time.Instant;
import java.util.List;

public interface JobSourcePort {
    String source();
    List<SourcePost> search(String keyword,int limit,Instant now);
    record SourcePost(String externalId,String sourceUrl,String title,String description,
                      Instant publishedAt,String country,String region,String contractEvidence) {}
}
