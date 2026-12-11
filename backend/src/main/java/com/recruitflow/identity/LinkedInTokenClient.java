package com.recruitflow.identity;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.oauth2.client.endpoint.OAuth2AccessTokenResponseClient;
import org.springframework.security.oauth2.client.endpoint.OAuth2AuthorizationCodeGrantRequest;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.endpoint.OAuth2AccessTokenResponse;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;

final class LinkedInTokenClient implements OAuth2AccessTokenResponseClient<OAuth2AuthorizationCodeGrantRequest> {
    private static final Logger LOG=LoggerFactory.getLogger(LinkedInTokenClient.class);
    private static final Set<String> ERRORS=Set.of("invalid_client","invalid_grant","invalid_request","invalid_redirect_uri","invalid_scope","unauthorized_client","unsupported_grant_type","access_denied","server_error","temporarily_unavailable");
    private final ObjectMapper json;
    private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).followRedirects(HttpClient.Redirect.NEVER).build();
    LinkedInTokenClient(ObjectMapper json){this.json=json;}
    private static String enc(String s){return URLEncoder.encode(s,StandardCharsets.UTF_8);}
    static String form(OAuth2AuthorizationCodeGrantRequest request){
        var registration=request.getClientRegistration();
        var exchange=request.getAuthorizationExchange();
        String body="grant_type=authorization_code&code="+enc(exchange.getAuthorizationResponse().getCode())
            +"&redirect_uri="+enc(exchange.getAuthorizationRequest().getRedirectUri())
            +"&client_id="+enc(registration.getClientId())+"&client_secret="+enc(registration.getClientSecret());
        String verifier=exchange.getAuthorizationRequest().getAttribute("code_verifier");
        if(verifier!=null&&!verifier.isBlank())body+="&code_verifier="+enc(verifier);
        return body;
    }
    private static OAuth2AuthorizationException reject(String code){
        return new OAuth2AuthorizationException(new OAuth2Error(code));
    }
    static OAuth2AccessTokenResponse parse(JsonNode node,Set<String> requestedScopes){
        String access=node.path("access_token").asText("");
        String id=node.path("id_token").asText("");
        String type=node.path("token_type").asText("Bearer");
        long seconds=node.path("expires_in").asLong(0);
        if(access.isBlank()||id.isBlank()||!"Bearer".equalsIgnoreCase(type)||seconds<=0||seconds>31_536_000)
            throw reject("invalid_token_response");
        Set<String> scopes=new HashSet<>(requestedScopes);
        if(node.hasNonNull("scope")){
            scopes.clear();
            for(String item:node.path("scope").asText("").split("[,\\s]+"))if(!item.isBlank())scopes.add(item);
        }
        if(!scopes.contains("openid"))throw reject("invalid_scope");
        return OAuth2AccessTokenResponse.withToken(access).tokenType(OAuth2AccessToken.TokenType.BEARER)
            .expiresIn(seconds).scopes(scopes).additionalParameters(Map.of("id_token",id)).build();
    }
    @Override public OAuth2AccessTokenResponse getTokenResponse(OAuth2AuthorizationCodeGrantRequest request){
        try{
            URI endpoint=URI.create(request.getClientRegistration().getProviderDetails().getTokenUri());
            var req=HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(20))
                .header("Content-Type","application/x-www-form-urlencoded")
                .header("Accept","application/json")
                .POST(HttpRequest.BodyPublishers.ofString(form(request))).build();
            var res=http.send(req,HttpResponse.BodyHandlers.ofInputStream());
            try(var in=res.body()){
                byte[] bytes=in.readNBytes(131073);
                if(bytes.length>131072){LOG.warn("LinkedIn token exchange: response too large");throw reject("invalid_token_response");}
                if(res.statusCode()!=200){
                    String code="invalid_token_response";
                    try{String candidate=json.readTree(bytes).path("error").asText("");if(ERRORS.contains(candidate))code=candidate;}catch(RuntimeException ignored){}
                    LOG.warn("LinkedIn token exchange rejected: HTTP {} category {}",res.statusCode(),code);
                    throw reject(code);
                }
                JsonNode node=json.readTree(bytes);
                try{return parse(node,request.getAuthorizationExchange().getAuthorizationRequest().getScopes());}
                catch(OAuth2AuthorizationException ex){LOG.warn("LinkedIn token exchange: invalid success response (access_token_present={}, id_token_present={}, expires_in_present={})",node.hasNonNull("access_token"),node.hasNonNull("id_token"),node.hasNonNull("expires_in"));throw ex;}
            }
        }catch(OAuth2AuthorizationException ex){throw ex;}
        catch(InterruptedException ex){Thread.currentThread().interrupt();LOG.warn("LinkedIn token exchange interrupted");throw reject("invalid_token_response");}
        catch(Exception ex){LOG.warn("LinkedIn token exchange transport failure: {}",ex.getClass().getSimpleName());throw reject("invalid_token_response");}
    }
}
