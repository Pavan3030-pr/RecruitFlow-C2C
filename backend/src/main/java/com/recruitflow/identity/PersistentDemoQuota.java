package com.recruitflow.identity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
@Component
public class PersistentDemoQuota {
    private final JdbcTemplate jdbc;
    public PersistentDemoQuota(JdbcTemplate jdbc){this.jdbc=jdbc;}
    public boolean tryAcquire(){
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT acquire_demo_signup_slot()",Boolean.class));
    }
}
