package com.recruitflow;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class BootstrapIntegrationTest {
    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;

    HttpResponse<String> get(String path) throws Exception {
        try (var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()) {
            return client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .timeout(Duration.ofSeconds(10)).GET().build(), HttpResponse.BodyHandlers.ofString());
        }
    }

    @Test void healthIsPublicAndMinimal() throws Exception {
        var response = get("/api/v1/health");
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).isEqualTo("{\"status\":\"UP\"}");
    }

    @Test void unimplementedApisAreClosed() throws Exception {
        assertThat(get("/api/v1/jobs").statusCode()).isIn(401, 403);
        assertThat(get("/api/v1/session").statusCode()).isIn(401, 403);
    }

    @Test void flywayCreatedWorkspaceTables() {
        Integer tables = jdbc.queryForObject("select count(*) from information_schema.tables where table_schema = 'public' and table_name in ('workspaces','users','memberships')", Integer.class);
        assertThat(tables).isEqualTo(3);
        assertThat(jdbc.queryForObject("select count(*) from flyway_schema_history where success", Integer.class)).isGreaterThanOrEqualTo(1);
    }
}
