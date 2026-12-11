package com.recruitflow;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.assertj.core.api.Assertions.assertThat;

/** Exercise Spring's real authorization-code/OIDC filters with an in-process signed test IdP.
 * No external requests or provider credentials are used. */
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={
    "app.auth.mode=AUTHORIZED_TEST","app.auth.demo-enabled=false","app.auth.linkedin-enabled=true",
    "app.auth.linkedin-client-id=mock-client","app.auth.linkedin-client-secret=mock-secret",
    "app.auth.base-url=http://localhost:5173","server.servlet.session.cookie.secure=false"
})
@Import(LinkedInSignedCallbackTest.LocalProvider.class)
class LinkedInSignedCallbackTest {
    static final String ISSUER="https://www.linkedin.com";
    static final AtomicReference<String> TOKEN=new AtomicReference<>();
    static final RSAKey KEY=key();
    static final HttpServer IDP=server();
    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;

    static RSAKey key(){try{return new RSAKeyGenerator(2048).keyID("test-key").generate();}catch(Exception e){throw new ExceptionInInitializerError(e);}}
    static HttpServer server(){
        try{
            var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
            server.createContext("/jwks",e->{
                byte[] bytes=new JWKSet(KEY.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
                e.getResponseHeaders().set("Content-Type","application/json");
                e.sendResponseHeaders(200,bytes.length);
                try(var out=e.getResponseBody()){out.write(bytes);}
            });
            server.createContext("/token",e->{
                try(var in=e.getRequestBody()){in.readAllBytes();}
                String body="{\"access_token\":\"synthetic-access-token\",\"token_type\":\"Bearer\",\"expires_in\":300,\"scope\":\"openid profile\",\"id_token\":\""+TOKEN.get()+"\"}";
                byte[] bytes=body.getBytes(StandardCharsets.UTF_8);
                e.getResponseHeaders().set("Content-Type","application/json");
                e.sendResponseHeaders(200,bytes.length);
                try(var out=e.getResponseBody()){out.write(bytes);}
            });
            server.start();return server;
        }catch(Exception e){throw new ExceptionInInitializerError(e);}
    }
    @AfterAll static void shutdown(){IDP.stop(0);}
    @TestConfiguration
    static class LocalProvider{
        @Bean @Primary ClientRegistrationRepository mockRegistration(){
            String local="http://127.0.0.1:"+IDP.getAddress().getPort();
            var registration=ClientRegistration.withRegistrationId("linkedin")
                .clientId("mock-client").clientSecret("mock-secret")
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_POST)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri("http://localhost:5173/login/oauth2/code/linkedin")
                .scope("openid","profile")
                .authorizationUri(local+"/authorize").tokenUri(local+"/token").jwkSetUri(local+"/jwks")
                .issuerUri(ISSUER).userNameAttributeName("sub").clientName("Mock LinkedIn").build();
            return new InMemoryClientRegistrationRepository(registration);
        }
    }
    String sign(String subject,String nonce,String audience,Instant expiry,String issuer)throws Exception{
        var claims=new JWTClaimsSet.Builder().issuer(issuer).subject(subject).audience(audience)
            .issueTime(Date.from(Instant.now().minusSeconds(5))).expirationTime(Date.from(expiry))
            .claim("nonce",nonce).claim("name","Synthetic operator").build();
        var jwt=new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(KEY.getKeyID()).build(),claims);
        jwt.sign(new RSASSASigner(KEY));return jwt.serialize();
    }
    static Map<String,String> parameters(String location){
        Map<String,String> params=new HashMap<>();
        for(String p:URI.create(location).getRawQuery().split("&")){
            String[] parts=p.split("=",2);
            params.put(URLDecoder.decode(parts[0],StandardCharsets.UTF_8),URLDecoder.decode(parts[1],StandardCharsets.UTF_8));
        }
        return params;
    }
    HttpResponse<String> get(HttpClient c,String path)throws Exception{
        return c.send(HttpRequest.newBuilder(URI.create("http://localhost:"+port+path)).GET().build(),HttpResponse.BodyHandlers.ofString());
    }
    HttpClient browser(){return HttpClient.newBuilder().cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ALL)).followRedirects(HttpClient.Redirect.NEVER).build();}
    void provision(String subject,String role){
        UUID uid=UUID.randomUUID(),wid=UUID.randomUUID();
        jdbc.update("INSERT INTO users(id,issuer,subject,display_name) VALUES(?,?,?,?)",uid,ISSUER,subject,"Synthetic reviewer");
        jdbc.update("INSERT INTO workspaces(id,name,mode) VALUES(?,?,?)",wid,"Authorized test","AUTHORIZED_TEST");
        jdbc.update("INSERT INTO memberships(workspace_id,user_id,role) VALUES(?,?,?)",wid,uid,role);
    }
    void callback(String subject,boolean badNonce,String audience,Instant expiry,boolean success)throws Exception{callback(subject,badNonce,audience,expiry,success,ISSUER);}
    void callback(String subject,boolean badNonce,String audience,Instant expiry,boolean success,String issuer)throws Exception{
        try(var browser=browser()){
            var authorization=get(browser,"/oauth2/authorization/linkedin");
            assertThat(authorization.statusCode()).isEqualTo(302);
            var params=parameters(authorization.headers().firstValue("location").orElseThrow());
            assertThat(params.get("state")).isNotBlank();
            assertThat(params.get("nonce")).isNotBlank();
            TOKEN.set(sign(subject,badNonce?"wrong-nonce":params.get("nonce"),audience,expiry,issuer));
            var callback=get(browser,"/login/oauth2/code/linkedin?code=synthetic-code&state="+URLEncoder.encode(params.get("state"),StandardCharsets.UTF_8));
            assertThat(callback.statusCode()).isEqualTo(302);
            assertThat(callback.headers().firstValue("location").orElseThrow()).endsWith(success?"/?auth=success":"/?auth=denied");
            var session=get(browser,"/api/v1/session");
            assertThat(session.statusCode()).isEqualTo(success?200:401);
            if(success)assertThat(session.body()).contains("\"role\":\"REVIEWER\"","\"workspaceMode\":\"AUTHORIZED_TEST\"").doesNotContain("synthetic-access-token");
        }
    }
    @Test void signedCallbackAcceptsOnlyValidEnrolledIdentity()throws Exception{
        String subject=UUID.randomUUID().toString();provision(subject,"REVIEWER");
        Instant future=Instant.now().plusSeconds(300);
        callback(subject,false,"mock-client",future,true);
        callback(subject,false,"mock-client",future,true,"https://www.linkedin.com/oauth");
        callback(subject,false,"mock-client",future,false,"https://untrusted.example.org");
        callback(subject,false,"wrong-audience",future,false,"https://www.linkedin.com/oauth");
        callback(subject,true,"mock-client",future,false);
        callback(subject,false,"wrong-audience",future,false);
        callback(subject,false,"mock-client",Instant.now().minusSeconds(300),false);
        callback(UUID.randomUUID().toString(),false,"mock-client",future,false);
    }
}
