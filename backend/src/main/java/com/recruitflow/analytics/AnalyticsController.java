package com.recruitflow.analytics;

import com.recruitflow.identity.IdentityService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/analytics")
public class AnalyticsController {
    private final AnalyticsService analytics;
    private final IdentityService identities;
    public AnalyticsController(AnalyticsService analytics,IdentityService identities){this.analytics=analytics;this.identities=identities;}
    @GetMapping("/summary")
    public ResponseEntity<AnalyticsService.Summary> summary(Authentication auth){
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(analytics.summary(identities.requireCurrent(auth)));
    }
}
