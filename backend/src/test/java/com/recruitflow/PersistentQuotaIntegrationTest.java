package com.recruitflow;
import com.recruitflow.identity.PersistentDemoQuota;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import static org.assertj.core.api.Assertions.assertThat;
@SpringBootTest
class PersistentQuotaIntegrationTest {
    @Autowired PersistentDemoQuota quota; @Autowired JdbcTemplate jdbc;
    @Test @Transactional void databaseQuotaIsSharedAndBounded(){
        jdbc.update("DELETE FROM demo_signup_quota");
        for(int i=0;i<30;i++)assertThat(quota.tryAcquire()).isTrue();
        assertThat(new PersistentDemoQuota(jdbc).tryAcquire()).isFalse();
        assertThat(jdbc.queryForObject("SELECT max(used) FROM demo_signup_quota",Integer.class)).isEqualTo(30);
        // Test transaction rolls back, avoiding interference with other HTTP tests.
    }
}
