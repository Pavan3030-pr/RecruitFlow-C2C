package com.recruitflow.platform;

import org.flywaydb.core.Flyway;

/** One-shot migration command. Never starts the HTTP server. */
public final class DatabaseMigrationMain {
    private DatabaseMigrationMain(){}
    public static void main(String[] args){
        String url=required("DB_URL"), user=required("DB_USER"), password=required("DB_PASSWORD");
        if(!"recruitflow_migration".equals(user))throw new IllegalStateException("Dedicated migration identity required");
        Flyway.configure().dataSource(url,user,password).cleanDisabled(true)
                .locations("classpath:db/migration").load().migrate();
    }
    private static String required(String key){
        String value=System.getenv(key);
        if(value==null||value.isBlank())throw new IllegalStateException("Missing "+key);
        return value;
    }
}
