package com.recruitflow.identity;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.net.URI;
import java.util.Set;

@Component
public final class AuthSettings {
    public final String mode;
    public final boolean demoEnabled;
    public final boolean linkedinEnabled;
    public final String baseUrl;
    final String clientId;
    final String clientSecret;

    public AuthSettings(@Value("${app.auth.mode}") String mode,
                        @Value("${app.auth.demo-enabled}") boolean demoEnabled,
                        @Value("${app.auth.linkedin-enabled}") boolean linkedinEnabled,
                        @Value("${app.auth.base-url}") String baseUrl,
                        @Value("${app.auth.linkedin-client-id}") String clientId,
                        @Value("${app.auth.linkedin-client-secret}") String clientSecret,
                        @Value("${server.servlet.session.cookie.secure}") boolean secureCookie) {
        if (!Set.of("DEMO", "AUTHORIZED_TEST", "ASSESSMENT").contains(mode)) throw new IllegalStateException("Invalid application mode");
        if (demoEnabled && !Set.of("DEMO","ASSESSMENT").contains(mode)) throw new IllegalStateException("Demo login forbidden outside demo mode");
        if (linkedinEnabled && (!Set.of("AUTHORIZED_TEST","ASSESSMENT").contains(mode) || (demoEnabled && !mode.equals("ASSESSMENT")) || clientId.isBlank() || clientSecret.isBlank()))
            throw new IllegalStateException("LinkedIn requires authorized-test mode and configured credentials");
        if(mode.equals("ASSESSMENT")&&(!demoEnabled||!linkedinEnabled))throw new IllegalStateException("Assessment requires isolated demo and owner login");
        URI uri = URI.create(baseUrl);
        boolean loopback = Set.of("localhost", "127.0.0.1", "[::1]").contains(uri.getHost() == null ? "" : uri.getHost());
        if (uri.getHost() == null || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null ||
                !(uri.getPath().isEmpty() || uri.getPath().equals("/")) ||
                !("https".equals(uri.getScheme()) || ("http".equals(uri.getScheme()) && loopback)))
            throw new IllegalStateException("APP_BASE_URL must be an HTTPS origin or loopback HTTP origin");
        if (!loopback && !secureCookie) throw new IllegalStateException("HTTPS deployment requires secure session cookies");
        this.mode = mode;
        this.demoEnabled = demoEnabled;
        this.linkedinEnabled = linkedinEnabled;
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length()-1) : baseUrl;
        this.clientId = clientId;
        this.clientSecret = clientSecret;
    }
}
