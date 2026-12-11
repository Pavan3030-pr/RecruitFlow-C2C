package com.recruitflow.platform;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.jdbc.core.JdbcTemplate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Configuration(proxyBeanMethods=false)
@EnableScheduling
@ConditionalOnProperty(name="app.security.retention-enabled",havingValue="true")
public class DemoRetention {
    private static final Logger LOG=LoggerFactory.getLogger(DemoRetention.class);
    private final JdbcTemplate jdbc;
    public DemoRetention(JdbcTemplate jdbc){this.jdbc=jdbc;}
    @Scheduled(initialDelay=60000,fixedDelay=3600000)
    public void purge(){
        // Bounded batches; SKIP LOCKED permits concurrent workers.
        for(int i=0;i<10;i++){
            Integer removed=jdbc.queryForObject("SELECT purge_expired_demo_workspaces(100)",Integer.class);
            if(removed==null||removed<100)return;
        }
        LOG.warn("Demo retention batch budget reached; remaining workspaces will be processed at the next interval");
    }
}
