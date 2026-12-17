package com.recruitflow.platform;

import com.recruitflow.identity.AuthSettings;
import jakarta.servlet.DispatcherType;
import com.recruitflow.identity.IdentityService;
import com.recruitflow.identity.SessionLogin;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;

@Configuration
public class SecurityConfiguration {
    private static final org.slf4j.Logger LOG=org.slf4j.LoggerFactory.getLogger(SecurityConfiguration.class);
    @Bean SecurityContextRepository securityContexts() { return new HttpSessionSecurityContextRepository(); }
    @Bean CsrfTokenRepository csrfTokens() { return new HttpSessionCsrfTokenRepository(); }

    @Bean
    SecurityFilterChain filterChain(HttpSecurity http, AuthSettings settings, IdentityService identities,
            SessionLogin login, SecurityContextRepository contexts, CsrfTokenRepository csrf,
            ObjectProvider<ClientRegistrationRepository> registrationProvider,
            ObjectProvider<OAuth2AuthorizedClientService> clientProvider,
            ObjectProvider<org.springframework.security.oauth2.client.endpoint.OAuth2AccessTokenResponseClient<org.springframework.security.oauth2.client.endpoint.OAuth2AuthorizationCodeGrantRequest>> tokenClientProvider) throws Exception {
        http.securityContext(c -> c.securityContextRepository(contexts).requireExplicitSave(true))
            .csrf(c -> c.csrfTokenRepository(csrf))
            .requestCache(c -> c.disable())
            .authorizeHttpRequests(auth -> {
                auth.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll();
                auth.requestMatchers(HttpMethod.GET,"/api/v1/health","/api/v1/auth/csrf","/api/v1/auth/capabilities").permitAll();
                if(settings.demoEnabled) auth.requestMatchers(HttpMethod.POST,"/api/v1/auth/demo").permitAll();
                if(settings.linkedinEnabled) auth.requestMatchers("/oauth2/authorization/linkedin","/login/oauth2/code/linkedin").permitAll();
                auth.requestMatchers(HttpMethod.GET,"/api/v1/integrations/gmail-test","/api/v1/integrations/ai-test","/api/v1/session","/api/v1/jobs","/api/v1/jobs/*","/api/v1/discovery/runs/*","/api/v1/contacts","/api/v1/templates","/api/v1/candidates","/api/v1/candidates/*","/api/v1/candidates/*/consent-history","/api/v1/candidates/*/resumes","/api/v1/candidates/*/resumes/*","/api/v1/candidates/*/resumes/*/export","/api/v1/candidates/*/resumes/*/document","/api/v1/candidates/*/resumes/*/pdf","/api/v1/drafts","/api/v1/drafts/*","/api/v1/outreach/attempts","/api/v1/outreach/attempts/*","/api/v1/outreach/attempts/*/conversation","/api/v1/analytics/summary","/api/v1/audit").authenticated();
                auth.requestMatchers(HttpMethod.POST,"/api/v1/integrations/ai-test/check","/api/v1/integrations/gmail-test/send","/api/v1/integrations/gmail-test/sync","/api/v1/integrations/gmail-test/follow-up","/api/v1/integrations/gmail-test/opt-out","/api/v1/discovery/runs","/api/v1/discovery/import","/api/v1/discovery/import-text","/api/v1/jobs/*/contacts/*/review","/api/v1/templates","/api/v1/drafts","/api/v1/drafts/batch","/api/v1/drafts/*/approve","/api/v1/drafts/*/send","/api/v1/candidates","/api/v1/candidates/*/resumes","/api/v1/candidates/*/resumes/import-document","/api/v1/candidates/*/resumes/*/layout-export","/api/v1/candidates/*/resumes/*/match","/api/v1/candidates/*/resumes/*/approve","/api/v1/drafts/*/follow-up","/api/v1/outreach/attempts/*/events").authenticated();
                auth.requestMatchers(HttpMethod.PUT,"/api/v1/suppressions/*","/api/v1/drafts/*","/api/v1/candidates/*","/api/v1/candidates/*/consent").authenticated();
                auth.requestMatchers(HttpMethod.DELETE,"/api/v1/candidates/*","/api/v1/candidates/*/resumes/*").authenticated();
                auth.anyRequest().denyAll();
            })
            .exceptionHandling(ex -> ex.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED))
                .accessDeniedHandler((request,response,denied) -> {
                    response.setStatus(403);
                    response.setContentType("application/problem+json");
                    response.setHeader("Cache-Control","no-store");
                    response.getWriter().write("{\"title\":\"Access denied\",\"status\":403}");
                }))
            .formLogin(form -> form.disable()).httpBasic(basic -> basic.disable())
            .sessionManagement(s -> s.sessionFixation(f -> f.changeSessionId()))
            .headers(h -> h.contentSecurityPolicy(c -> c.policyDirectives("default-src 'none'; frame-ancestors 'none'")))
            .logout(l -> l.logoutUrl("/api/v1/auth/logout").invalidateHttpSession(true).clearAuthentication(true)
                .deleteCookies("JSESSIONID").logoutSuccessHandler((req,res,auth) -> res.setStatus(204)));
        if(settings.linkedinEnabled) {
            var registrations=registrationProvider.getObject();
            var clients=clientProvider.getObject();
            http.oauth2Login(o -> o.clientRegistrationRepository(registrations).authorizedClientService(clients)
                .tokenEndpoint(t -> t.accessTokenResponseClient(tokenClientProvider.getObject()))
                .successHandler((req,res,auth) -> {
                    try {
                        if (!(auth.getPrincipal() instanceof OidcUser oidc)) throw new IllegalStateException("OIDC required");
                        var principal=identities.assessmentLinkedIn(oidc.getIssuer().toString(),oidc.getSubject(),oidc.getEmail(),oidc.getEmailVerified());
                        login.establish(principal,req,res);
                        res.sendRedirect("/?auth=success");
                    } catch (RuntimeException ex) {
                        LOG.warn("LinkedIn callback enrollment failed: {}",ex.getClass().getSimpleName());
                        SecurityContextHolder.clearContext();
                        var session=req.getSession(false); if(session!=null) session.invalidate();
                        res.sendRedirect("/?auth=denied");
                    } finally { clients.removeAuthorizedClient("linkedin",auth.getName()); }
                })
                .failureHandler((req,res,error) -> {
                    String code=error instanceof org.springframework.security.oauth2.core.OAuth2AuthenticationException oauthFailure?oauthFailure.getError().getErrorCode():"other";
                    LOG.warn("LinkedIn OAuth callback rejected: {}",java.util.Set.of("invalid_id_token","invalid_nonce","invalid_state_parameter","authorization_request_not_found","invalid_token_response","invalid_user_info_response","access_denied","invalid_client","invalid_grant","invalid_request","invalid_redirect_uri","invalid_scope","unauthorized_client","unsupported_grant_type","server_error","temporarily_unavailable").contains(code)?code:"other");
                    SecurityContextHolder.clearContext();
                    var session=req.getSession(false); if(session!=null) session.invalidate();
                    res.sendRedirect("/?auth=denied");
                }));
        }
        return http.build();
    }
}
