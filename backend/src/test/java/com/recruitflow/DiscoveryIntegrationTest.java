package com.recruitflow;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import java.net.*;
import java.net.http.*;
import java.time.Duration;
import java.util.UUID;
import java.util.regex.Pattern;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={
    "app.auth.demo-enabled=true","app.auth.mode=DEMO","app.auth.linkedin-enabled=false","server.servlet.session.cookie.secure=false"
})
class DiscoveryIntegrationTest {
    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    final class Browser implements AutoCloseable {
        final HttpClient client=HttpClient.newBuilder().cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ALL)).connectTimeout(Duration.ofSeconds(5)).build();
        HttpResponse<String> call(String method,String path,String body,String csrf)throws Exception{
            var b=HttpRequest.newBuilder(URI.create("http://localhost:"+port+path)).timeout(Duration.ofSeconds(10));
            if(csrf!=null)b.header("X-CSRF-TOKEN",csrf);
            if(body!=null)b.header("Content-Type","application/json");
            return client.send(b.method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(body)).build(),HttpResponse.BodyHandlers.ofString());
        }
        String csrf()throws Exception{return field(call("GET","/api/v1/auth/csrf",null,null).body(),"token");}
        UUID login()throws Exception{return UUID.fromString(field(call("POST","/api/v1/auth/demo",null,csrf()).body(),"workspaceId"));}
        HttpResponse<String> search(String keyword)throws Exception{return call("POST","/api/v1/discovery/runs","{\"source\":\"DEMO\",\"keyword\":\""+keyword+"\",\"limit\":50}",csrf());}
        public void close(){client.close();}
    }
    static String field(String body,String key){var m=Pattern.compile("\""+key+"\"\\s*:\\s*\"([^\"]+)\"").matcher(body);assertThat(m.find()).as(key).isTrue();return m.group(1);}
    @Test void discoveryDeduplicatesAndIsolatesWorkspace()throws Exception{
        try(var a=new Browser();var b=new Browser()){
            assertThat(a.call("GET","/api/v1/jobs",null,null).statusCode()).isEqualTo(401);
            UUID ws=a.login();b.login();
            assertThat(a.call("POST","/api/v1/discovery/runs","{\"source\":\"DEMO\",\"keyword\":\"Java Developer\"}",null).statusCode()).isEqualTo(403);
            var first=a.search("Java Developer");assertThat(first.statusCode()).isEqualTo(201);
            assertThat(first.body()).contains("\"status\":\"COMPLETED\"","\"pending\":0","\"eligible\":2","\"review\":1");
            UUID run=UUID.fromString(field(first.body(),"id"));
            var versions=jdbc.queryForList("SELECT id,version FROM jobs WHERE workspace_id=? ORDER BY id",ws);
            assertThat(a.search("Java Developer").statusCode()).isEqualTo(201);
            // Refreshing unchanged source evidence must not invalidate approved resume/outreach revisions.
            assertThat(jdbc.queryForList("SELECT id,version FROM jobs WHERE workspace_id=? ORDER BY id",ws)).isEqualTo(versions);
            Integer count=jdbc.queryForObject("SELECT count(*) FROM jobs WHERE workspace_id=?",Integer.class,ws);
            assertThat(count).isPositive();
            assertThat(jdbc.queryForObject("SELECT count(*) FROM run_posts WHERE workspace_id=? AND run_id=?",Integer.class,ws,run)).isEqualTo(count);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM discovery_runs WHERE workspace_id=?",Integer.class,ws)).isEqualTo(2);
            UUID altered=jdbc.queryForObject("SELECT id FROM jobs WHERE workspace_id=? AND classification='ELIGIBLE' ORDER BY id LIMIT 1",UUID.class,ws);
            Long oldVersion=jdbc.queryForObject("SELECT version FROM jobs WHERE id=?",Long.class,altered);
            jdbc.update("UPDATE jobs SET description='Changed job evidence' WHERE id=?",altered);
            assertThat(a.search("Java Developer").statusCode()).isEqualTo(201);
            assertThat(jdbc.queryForObject("SELECT version FROM jobs WHERE id=?",Long.class,altered)).isEqualTo(oldVersion+1);
            var page=a.call("GET","/api/v1/jobs?limit=1",null,null);
            assertThat(page.statusCode()).isEqualTo(200);
            String job=field(page.body(),"id"),cursor=field(page.body(),"nextCursor");
            assertThat(page.body()).contains("example.invalid","reasons","DEMO");
            assertThat(a.call("GET","/api/v1/jobs?limit=1&cursor="+cursor,null,null).body()).doesNotContain("\"id\":\""+job+"\"");
            assertThat(a.call("GET","/api/v1/jobs?keyword=other&cursor="+cursor,null,null).statusCode()).isEqualTo(400);
            var eligible=a.call("GET","/api/v1/jobs?decision=ELIGIBLE",null,null);
            assertThat(eligible.statusCode()).isEqualTo(200);
            assertThat(eligible.body()).contains("C2C_ACCEPTED","US_CONFIRMED","JAVA_ROLE").doesNotContain("W2 only opportunity","future-dated");
            jdbc.update("UPDATE jobs SET published_at=CURRENT_TIMESTAMP-INTERVAL '25 hours' WHERE workspace_id=? AND classification='ELIGIBLE'",ws);
            assertThat(a.call("GET","/api/v1/jobs?decision=ELIGIBLE",null,null).body()).contains("\"items\":[]");
            assertThat(a.call("GET","/api/v1/jobs?decision=REJECTED",null,null).body()).contains("STALE");
            UUID staleId=jdbc.queryForObject("SELECT id FROM jobs WHERE workspace_id=? AND classification='ELIGIBLE' LIMIT 1",UUID.class,ws);
            var stale=a.call("GET","/api/v1/jobs/"+staleId,null,null);
            assertThat(stale.body()).contains("STALE","REJECTED").doesNotContain("WITHIN_24H");
            jdbc.update("UPDATE jobs SET published_at=NULL WHERE id=?",staleId);
            assertThat(a.call("GET","/api/v1/jobs/"+staleId,null,null).body()).contains("INVALID_TIMESTAMP","REJECTED").doesNotContain("WITHIN_24H");
            assertThat(a.call("GET","/api/v1/jobs?decision=ELIGIBLE",null,null).body()).contains("\"items\":[]");
            assertThat(a.call("GET","/api/v1/discovery/runs/"+run,null,null).body()).contains("\"eligible\":2");
            assertThat(b.call("GET","/api/v1/jobs/"+job,null,null).statusCode()).isEqualTo(404);
            assertThat(b.call("GET","/api/v1/discovery/runs/"+run,null,null).statusCode()).isEqualTo(404);
            assertThat(b.call("GET","/api/v1/jobs",null,null).body()).contains("\"items\":[]");
            assertThat(a.call("POST","/api/v1/discovery/runs","{\"source\":\"APPROVED\",\"keyword\":\"C2C\"}",a.csrf()).statusCode()).isEqualTo(403);
            assertThat(a.call("POST","/api/v1/discovery/runs","{\"source\":\"DEMO\",\"keyword\":\"C2C\",\"limit\":101}",a.csrf()).statusCode()).isEqualTo(400);
            jdbc.update("UPDATE memberships SET role='REVIEWER' WHERE workspace_id=?",ws);
            assertThat(a.search("C2C").statusCode()).isEqualTo(403);
            assertThat(a.call("GET","/api/v1/jobs",null,null).statusCode()).isEqualTo(200);
        }
    }
}

