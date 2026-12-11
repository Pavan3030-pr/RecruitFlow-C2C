package com.recruitflow.identity;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class AuthController {
    private final IdentityService identities;
    private final SessionLogin login;
    private final AuthSettings settings;
    private final DemoLoginLimiter limiter;
    private final PersistentDemoQuota quota;
    @org.springframework.beans.factory.annotation.Autowired private org.springframework.beans.factory.ObjectProvider<com.recruitflow.discovery.ApprovedFeedSource> approvedFeed;
    public AuthController(IdentityService identities,SessionLogin login,AuthSettings settings,DemoLoginLimiter limiter,PersistentDemoQuota quota) {
        this.identities=identities; this.login=login; this.settings=settings; this.limiter=limiter; this.quota=quota;
    }
    record SessionView(UUID userId,UUID workspaceId,String displayName,String role,String workspaceMode) {
        static SessionView from(WorkspacePrincipal p) {return new SessionView(p.userId(),p.workspaceId(),p.displayName(),p.role(),p.workspaceMode());}
    }
    @GetMapping("/auth/csrf")
    public ResponseEntity<Map<String,String>> csrf(CsrfToken token) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("token",token.getToken(),"headerName",token.getHeaderName()));
    }
    @GetMapping("/auth/capabilities")
    public ResponseEntity<Map<String,Object>> capabilities() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of(
            "demoLogin",settings.demoEnabled,"linkedinLogin",settings.linkedinEnabled,
            "linkedinPostSearch",false,"approvedJobSearch",approvedFeed.getIfAvailable()!=null,"externalEmailDelivery",false,"mode",settings.mode));
    }
    @PostMapping("/auth/demo")
    public ResponseEntity<SessionView> demo(Authentication auth,HttpServletRequest request,HttpServletResponse response) {
        // A repeated request in the same authenticated demo session reuses that workspace.
        if(auth!=null && auth.getPrincipal() instanceof WorkspacePrincipal)
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(SessionView.from(identities.requireCurrent(auth)));
        if(!limiter.tryAcquire() || !quota.tryAcquire()) return ResponseEntity.status(429).header("Retry-After","60")
            .cacheControl(CacheControl.noStore()).build();
        var principal=identities.createDemo();
        login.establish(principal,request,response);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(SessionView.from(principal));
    }
    @GetMapping("/session")
    public ResponseEntity<SessionView> session(Authentication auth) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(SessionView.from(identities.requireCurrent(auth)));
    }
}
