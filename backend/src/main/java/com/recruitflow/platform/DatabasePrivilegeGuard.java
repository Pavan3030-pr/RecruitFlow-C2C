package com.recruitflow.platform;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
@Component
@ConditionalOnProperty(name="app.security.require-restricted-role",havingValue="true")
public class DatabasePrivilegeGuard implements ApplicationRunner {
    private final JdbcTemplate jdbc;
    public DatabasePrivilegeGuard(JdbcTemplate jdbc){this.jdbc=jdbc;}
    @Override public void run(ApplicationArguments args){
        Boolean unsafe=jdbc.queryForObject("""
            SELECT r.rolsuper OR r.rolcreaterole OR r.rolcreatedb OR r.rolbypassrls
              OR has_schema_privilege(current_user,'public','CREATE')
              OR has_table_privilege(current_user,'public.security_events','INSERT,UPDATE,DELETE,TRUNCATE')
              OR has_table_privilege(current_user,'public.memberships','INSERT,UPDATE,DELETE,TRUNCATE')
              OR has_table_privilege(current_user,'public.users','INSERT,UPDATE,DELETE,TRUNCATE')
              OR has_table_privilege(current_user,'public.workspaces','INSERT,DELETE,TRUNCATE')
              OR has_column_privilege(current_user,'public.workspaces','mode','UPDATE')
              OR has_column_privilege(current_user,'public.workspaces','created_at','UPDATE')
              OR EXISTS(SELECT 1 FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
                        WHERE n.nspname='public' AND c.relkind='r' AND pg_has_role(current_user,c.relowner,'USAGE'))
            FROM pg_roles r WHERE r.rolname=current_user
            """,Boolean.class);
        if(!Boolean.FALSE.equals(unsafe))throw new IllegalStateException("Restricted database runtime privileges required");
    }
}
