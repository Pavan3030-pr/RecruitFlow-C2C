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
            .issuerUri("https://www.linkedin.com/oauth")
            .userInfoUri("https://api.linkedin.com/v2/userinfo")
            .userNameAttributeName("sub")
            .clientName("LinkedIn").build();
        return new InMemoryClientRegistrationRepository(registration);
    }
    // Both exact LinkedIn issuer identifiers are documented; retain full OIDC and signature checks.
    @Bean
    org.springframework.security.oauth2.jwt.JwtDecoderFactory<ClientRegistration> linkedInDecoderFactory() {
        var factory=new org.springframework.security.oauth2.client.oidc.authentication.OidcIdTokenDecoderFactory();
        factory.setJwtValidatorFactory(registration -> {
            var current=org.springframework.security.oauth2.jwt.JwtValidators.createDefaultWithValidators(
                new org.springframework.security.oauth2.client.oidc.authentication.OidcIdTokenValidator(registration));
            if(!"linkedin".equals(registration.getRegistrationId()))return current;
            var legacy=org.springframework.security.oauth2.jwt.JwtValidators.createDefaultWithValidators(
                new org.springframework.security.oauth2.client.oidc.authentication.OidcIdTokenValidator(
                    ClientRegistration.withClientRegistration(registration).issuerUri("https://www.linkedin.com").build()));
            var metadata=org.springframework.security.oauth2.jwt.JwtValidators.createDefaultWithValidators(
                new org.springframework.security.oauth2.client.oidc.authentication.OidcIdTokenValidator(
                    ClientRegistration.withClientRegistration(registration).issuerUri("https://www.linkedin.com/oauth").build()));
            return token -> {
                String issuer=token.getClaimAsString("iss");
                return "https://www.linkedin.com".equals(issuer)?legacy.validate(token):
                    "https://www.linkedin.com/oauth".equals(issuer)?metadata.validate(token):current.validate(token);
            };
        });
        return factory;
    }
    @Bean
    org.springframework.security.oauth2.client.endpoint.OAuth2AccessTokenResponseClient<org.springframework.security.oauth2.client.endpoint.OAuth2AuthorizationCodeGrantRequest> linkedInTokenClient(tools.jackson.databind.ObjectMapper json){
        return new LinkedInTokenClient(json);
    }
    @Bean
    OAuth2AuthorizedClientService linkedInClients(ClientRegistrationRepository registrations) {
        return new InMemoryOAuth2AuthorizedClientService(registrations);
    }
}
