package com.recruitflow;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.regex.Pattern;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={
    "app.auth.demo-enabled=true","app.auth.mode=DEMO","app.auth.linkedin-enabled=false","server.servlet.session.cookie.secure=false"
})
class AuthenticationIntegrationTest {
    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    final class Browser implements AutoCloseable {
        final CookieManager cookies=new CookieManager(null,CookiePolicy.ACCEPT_ALL);
        final HttpClient client=HttpClient.newBuilder().cookieHandler(cookies).connectTimeout(Duration.ofSeconds(5)).build();
        HttpResponse<String> request(String method,String path,String csrf) throws Exception {
            var builder=HttpRequest.newBuilder(URI.create("http://localhost:"+port+path)).timeout(Duration.ofSeconds(10));
            if(csrf!=null) builder.header("X-CSRF-TOKEN",csrf);
            return client.send(builder.method(method,HttpRequest.BodyPublishers.noBody()).build(),HttpResponse.BodyHandlers.ofString());
        }
        String csrf() throws Exception {return field(request("GET","/api/v1/auth/csrf",null).body(),"token");}
        String sessionId(){return cookies.getCookieStore().getCookies().stream().filter(c->c.getName().equals("JSESSIONID")).findFirst().orElseThrow().getValue();}
        public void close(){client.close();}
    }
    static String field(String body,String key) {
        var match=Pattern.compile("\""+key+"\"\\s*:\\s*\"([^\"]+)\"").matcher(body);
        assertThat(match.find()).as("response field "+key).isTrue(); return match.group(1);
    }
    @Test void demoIsolationRotationCsrfAndLogout() throws Exception {
        try(var a=new Browser();var b=new Browser()){
            assertThat(a.request("GET","/api/v1/session",null).statusCode()).isEqualTo(401);
            assertThat(a.request("POST","/api/v1/auth/demo",null).statusCode()).isEqualTo(403);
            String token=a.csrf(),before=a.sessionId();
            var response=a.request("POST","/api/v1/auth/demo",token);
            assertThat(response.statusCode()).isEqualTo(200);
            String ws=field(response.body(),"workspaceId");
            assertThat(field(response.body(),"role")).isEqualTo("OPERATOR");
            assertThat(a.sessionId()).isNotEqualTo(before);
            assertThat(a.request("POST","/api/v1/auth/logout",token).statusCode()).isEqualTo(403);
            assertThat(field(a.request("GET","/api/v1/session",null).body(),"workspaceId")).isEqualTo(ws);
            assertThat(b.request("GET","/api/v1/session",null).statusCode()).isEqualTo(401);
            var second=b.request("POST","/api/v1/auth/demo",b.csrf());
            assertThat(second.statusCode()).isEqualTo(200);
            assertThat(field(second.body(),"workspaceId")).isNotEqualTo(ws);
            assertThat(field(a.request("POST","/api/v1/auth/demo",a.csrf()).body(),"workspaceId")).isEqualTo(ws);
            assertThat(a.request("GET","/api/v1/jobs",null).statusCode()).isEqualTo(200);
            assertThat(a.request("GET","/api/v1/outreach/attempts",null).statusCode()).isEqualTo(200);
            assertThat(a.request("GET","/api/v1/audit",null).statusCode()).isEqualTo(200);
            assertThat(b.request("GET","/api/v1/audit/unknown",null).statusCode()).isEqualTo(403);
            assertThat(a.request("POST","/api/v1/auth/logout",a.csrf()).statusCode()).isEqualTo(204);
            assertThat(a.request("GET","/api/v1/session",null).statusCode()).isEqualTo(401);
            assertThat(b.request("GET","/api/v1/session",null).statusCode()).isEqualTo(200);
        }
    }
    @Test void revokedMembershipFailsClosed() throws Exception {
        try(var a=new Browser()){
            var response=a.request("POST","/api/v1/auth/demo",a.csrf());
            var id=java.util.UUID.fromString(field(response.body(),"workspaceId"));
            jdbc.update("DELETE FROM memberships WHERE workspace_id=?",id);
            assertThat(a.request("GET","/api/v1/session",null).statusCode()).isIn(401,403);
        }
    }
    @Test void disabledLinkedInDoesNotRedirect() throws Exception {
        try(var a=new Browser()){
            assertThat(a.request("GET","/oauth2/authorization/linkedin",null).statusCode()).isEqualTo(401);
            assertThat(a.request("GET","/api/v1/auth/capabilities",null).body()).contains("\"linkedinLogin\":false","\"linkedinPostSearch\":false");
        }
    }
}
