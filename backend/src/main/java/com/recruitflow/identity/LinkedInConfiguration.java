package com.recruitflow.identity;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.client.InMemoryOAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;

@Configuration
@ConditionalOnProperty(name="app.auth.linkedin-enabled",havingValue="true")
public class LinkedInConfiguration {
    @Bean
    ClientRegistrationRepository linkedInRegistrations(AuthSettings settings) {
        var registration=ClientRegistration.withRegistrationId("linkedin")
            .clientId(settings.clientId).clientSecret(settings.clientSecret)
            .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_POST)
            .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
            .redirectUri(settings.baseUrl + "/login/oauth2/code/linkedin")
            .scope(settings.mode.equals("ASSESSMENT")?new String[]{"openid","profile","email"}:new String[]{"openid","profile"})
            .authorizationUri("https://www.linkedin.com/oauth/v2/authorization")
            .tokenUri("https://www.linkedin.com/oauth/v2/accessToken")
            .jwkSetUri("https://www.linkedin.com/oauth/openid/jwks")
            .issuerUri("https://www.linkedin.com")
            .userInfoUri("https://api.linkedin.com/v2/userinfo")
            .userNameAttributeName("sub")
            .clientName("LinkedIn").build();
        return new InMemoryClientRegistrationRepository(registration);
    }
    @Bean
    OAuth2AuthorizedClientService linkedInClients(ClientRegistrationRepository registrations) {
        return new InMemoryOAuth2AuthorizedClientService(registrations);
    }
}
