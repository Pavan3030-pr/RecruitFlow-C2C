package com.recruitflow.identity;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.stereotype.Component;
import java.util.List;

@Component
public final class SessionLogin {
    private final SecurityContextRepository contexts;
    private final CsrfTokenRepository csrf;
    public SessionLogin(SecurityContextRepository contexts, CsrfTokenRepository csrf) { this.contexts=contexts; this.csrf=csrf; }
    public void establish(WorkspacePrincipal principal,HttpServletRequest request,HttpServletResponse response) {
        request.getSession(true);
        request.changeSessionId();
        csrf.saveToken(null,request,response);
        var auth=UsernamePasswordAuthenticationToken.authenticated(principal,null,List.of(new SimpleGrantedAuthority("ROLE_"+principal.role())));
        var context=SecurityContextHolder.createEmptyContext();
        context.setAuthentication(auth);
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context,request,response);
    }
}
