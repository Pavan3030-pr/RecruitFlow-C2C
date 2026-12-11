package com.recruitflow.analytics;

import com.recruitflow.identity.WorkspacePrincipal;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import java.sql.*;
import java.time.*;
import java.util.*;

@Service
public class AnalyticsService {
    private final JdbcTemplate jdbc;
    private final Clock clock;
    public AnalyticsService(JdbcTemplate jdbc,Clock clock){this.jdbc=jdbc;this.clock=clock;}
    public record Jobs(long total,long eligible,long review,long rejected,long pending){}
    public record Contacts(long pending,long approved,long rejected,long blocked,long suppressed){}
    public record Messages(long simulated,long initial,long followup){}
    public record Run(UUID id,String keyword,String source,String status,Instant startedAt,long processed,long eligible,long review,long rejected,long pending){}
    public record QueueItem(UUID id,UUID jobId,String name,String jobTitle){}
    public record Summary(String mode,Instant asOf,Jobs jobs,Contacts contacts,Messages messages,List<Run> recentRuns,List<QueueItem> reviewQueue){}
    private static OffsetDateTime utc(Instant t){return t.atOffset(ZoneOffset.UTC);}
    private static UUID id(ResultSet r,String k)throws SQLException{return r.getObject(k,UUID.class);}
    private static Instant time(ResultSet r,String k)throws SQLException{return r.getObject(k,OffsetDateTime.class).toInstant();}
    private static final String CONTACTS="""
        WITH contact_states AS (
          SELECT jc.id,jc.job_id,jc.display_name,j.title,
              CASE WHEN s.contact_id IS NOT NULL THEN 'SUPPRESSED'
                   WHEN NOT jc.active OR NOT jc.permitted OR j.classification<>'ELIGIBLE'
                     OR j.published_at IS NULL OR j.published_at<? OR j.published_at>? THEN 'BLOCKED'
                   ELSE jc.review_state END AS state
          FROM job_contacts jc
          JOIN jobs j ON j.workspace_id=jc.workspace_id AND j.id=jc.job_id
          LEFT JOIN suppressions s ON s.workspace_id=jc.workspace_id AND s.contact_id=jc.contact_id
          WHERE jc.workspace_id=? AND j.source_mode=?
        )
        """;
    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public Summary summary(WorkspacePrincipal p){
        Instant now=clock.instant();OffsetDateTime lower=utc(now.minus(Duration.ofHours(24))),upper=utc(now);
        String mode=p.workspaceMode(),source="DEMO".equals(mode)?"DEMO":"APPROVED";
        Jobs jobs=jdbc.queryForObject("""
            WITH decisions AS (
              SELECT CASE WHEN classification<>'PENDING' AND
                (published_at IS NULL OR published_at<? OR published_at>?) THEN 'REJECTED'
                ELSE classification END AS decision
              FROM jobs WHERE workspace_id=? AND source_mode=?
            )
            SELECT count(*) AS total,
              count(*) FILTER(WHERE decision='ELIGIBLE') AS eligible,
              count(*) FILTER(WHERE decision='REVIEW') AS review,
              count(*) FILTER(WHERE decision='REJECTED') AS rejected,
              count(*) FILTER(WHERE decision='PENDING') AS pending
            FROM decisions
            """,(r,n)->new Jobs(r.getLong("total"),r.getLong("eligible"),r.getLong("review"),r.getLong("rejected"),r.getLong("pending")),lower,upper,p.workspaceId(),mode);
        Contacts contacts=jdbc.queryForObject(CONTACTS+"""
            SELECT count(*) FILTER(WHERE state='PENDING') AS pending,
              count(*) FILTER(WHERE state='APPROVED') AS approved,
              count(*) FILTER(WHERE state='REJECTED') AS rejected,
              count(*) FILTER(WHERE state='BLOCKED') AS blocked,
              count(*) FILTER(WHERE state='SUPPRESSED') AS suppressed
            FROM contact_states
            """,(r,n)->new Contacts(r.getLong("pending"),r.getLong("approved"),r.getLong("rejected"),r.getLong("blocked"),r.getLong("suppressed")),lower,upper,p.workspaceId(),mode);
        Messages messages=jdbc.queryForObject("""
            SELECT count(*) AS simulated,count(*) FILTER(WHERE kind='INITIAL') AS initial,
              count(*) FILTER(WHERE kind='FOLLOW_UP') AS followup
            FROM send_attempts WHERE workspace_id=? AND mode=? AND state='SIMULATED'
            """,(r,n)->new Messages(r.getLong("simulated"),r.getLong("initial"),r.getLong("followup")),p.workspaceId(),mode);
        var runs=jdbc.query("""
            WITH recent AS (
              SELECT id,query,source,status,created_at FROM discovery_runs
              WHERE workspace_id=? AND source=? ORDER BY created_at DESC,id DESC LIMIT 10
            )
            SELECT r.id,r.query,r.source,r.status,r.created_at,count(rp.job_id) AS processed,
              count(*) FILTER(WHERE rp.decision_snapshot='ELIGIBLE') AS eligible,
              count(*) FILTER(WHERE rp.decision_snapshot='REVIEW') AS review,
              count(*) FILTER(WHERE rp.decision_snapshot='REJECTED') AS rejected,
              count(*) FILTER(WHERE rp.decision_snapshot='PENDING') AS pending
            FROM recent r LEFT JOIN run_posts rp ON rp.workspace_id=? AND rp.run_id=r.id
            GROUP BY r.id,r.query,r.source,r.status,r.created_at ORDER BY r.created_at DESC,r.id DESC
            """,(r,n)->new Run(id(r,"id"),r.getString("query"),r.getString("source"),r.getString("status"),time(r,"created_at"),r.getLong("processed"),r.getLong("eligible"),r.getLong("review"),r.getLong("rejected"),r.getLong("pending")),p.workspaceId(),source,p.workspaceId());
        var queue=jdbc.query(CONTACTS+"SELECT id,job_id,display_name,title FROM contact_states WHERE state='PENDING' ORDER BY id LIMIT 5",
            (r,n)->new QueueItem(id(r,"id"),id(r,"job_id"),r.getString("display_name"),r.getString("title")),lower,upper,p.workspaceId(),mode);
        return new Summary(mode,now,jobs,contacts,messages,runs,queue);
    }
}
