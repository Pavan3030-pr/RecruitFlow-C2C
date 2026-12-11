package com.recruitflow;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import java.net.URI;
import java.net.http.*;
import java.net.CookieManager;
import java.net.CookiePolicy;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={
    "app.auth.mode=AUTHORIZED_TEST","app.auth.demo-enabled=false","app.auth.linkedin-enabled=true",
    "app.auth.linkedin-client-id=synthetic-ci-client","app.auth.linkedin-client-secret=synthetic-ci-secret",
    "app.auth.base-url=http://localhost:5173","server.servlet.session.cookie.secure=false"
})
class LinkedInConfigurationTest {
    @LocalServerPort int port;
    @Test void providerRedirectAndInvalidCallback() throws Exception {
        var cookies=new CookieManager(null,CookiePolicy.ACCEPT_ALL);
        try(var client=HttpClient.newBuilder().cookieHandler(cookies).followRedirects(HttpClient.Redirect.NEVER).build()){
            var root="http://localhost:"+port;
            var redirect=client.send(HttpRequest.newBuilder(URI.create(root+"/oauth2/authorization/linkedin")).GET().build(),HttpResponse.BodyHandlers.ofString());
            assertThat(redirect.statusCode()).isEqualTo(302);
            String location=redirect.headers().firstValue("location").orElseThrow();
            assertThat(location).startsWith("https://www.linkedin.com/oauth/v2/authorization?").contains("state=","nonce=","client_id=synthetic-ci-client").doesNotContain("synthetic-ci-secret");
            var invalid=client.send(HttpRequest.newBuilder(URI.create(root+"/login/oauth2/code/linkedin?code=fake&state=invalid")).GET().build(),HttpResponse.BodyHandlers.ofString());
            assertThat(invalid.statusCode()).isEqualTo(302);
            assertThat(invalid.headers().firstValue("location").orElseThrow()).endsWith("/?auth=denied");
            var session=client.send(HttpRequest.newBuilder(URI.create(root+"/api/v1/session")).GET().build(),HttpResponse.BodyHandlers.ofString());
            assertThat(session.statusCode()).isEqualTo(401);
        }
    }
}
