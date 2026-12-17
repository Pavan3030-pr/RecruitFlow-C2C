package com.recruitflow.discovery;

import com.recruitflow.identity.WorkspacePrincipal;
import com.recruitflow.contacts.ContactService;
import com.recruitflow.classification.EligibilityPolicy;
import java.time.Clock;
import java.time.Duration;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.*;

@Service
public class DiscoveryService {
    private final JdbcTemplate jdbc;
    private final Map<String,JobSourcePort> providers;
    private final EligibilityPolicy policy;
    private final Clock clock;
    private final ContactService contacts;
    public DiscoveryService(JdbcTemplate jdbc,List<JobSourcePort> providers,EligibilityPolicy policy,Clock clock,ContactService contacts){
        this.policy=policy;this.clock=clock;this.contacts=contacts;
        this.jdbc=jdbc;
        Map<String,JobSourcePort> registry=new HashMap<>();
        for(var p:providers)if(registry.put(p.source(),p)!=null)throw new IllegalStateException("Duplicate job source");
        this.providers=Map.copyOf(registry);
    }
    public record Run(UUID id,String status,String source,Instant clockAt,Map<String,Integer> counts,String errorCode){}
    public record Job(UUID id,String source,String externalId,String sourceUrl,String title,String description,Instant publishedAt,String country,String region,String contractEvidence,String decision,String sourceMode,List<String> reasons,Instant evaluatedAt,String contactCaptureState){}
    public record Page(List<Job> items,String nextCursor,Instant asOf){}
    private static OffsetDateTime utc(Instant t){return t==null?null:t.atOffset(ZoneOffset.UTC);}
    private static Instant instant(ResultSet r,String key)throws SQLException{var t=r.getObject(key,OffsetDateTime.class);return t==null?null:t.toInstant();}
    private static Job job(ResultSet r,int i,Instant asOf)throws SQLException{
        Instant published=instant(r,"published_at");
        String decision=r.getString("classification");
        var reasons=new ArrayList<String>();String raw=r.getString("reason_codes");
        if(raw!=null&&!raw.isBlank())reasons.addAll(Arrays.asList(raw.split(",")));
        // Current freshness is evaluated independently of the immutable historical run snapshot.
        if(!decision.equals("PENDING")){
            String temporal=published==null?"INVALID_TIMESTAMP":
                published.isAfter(asOf)?"FUTURE_TIMESTAMP":
                published.isBefore(asOf.minus(Duration.ofHours(24)))?"STALE":"WITHIN_24H";
            if(!temporal.equals("WITHIN_24H")){
                decision="REJECTED";
                reasons.removeIf(reason -> Set.of("WITHIN_24H","INVALID_TIMESTAMP","STALE","FUTURE_TIMESTAMP").contains(reason));
                reasons.add(0,temporal);
            }
        }
        return new Job(r.getObject("id",UUID.class),r.getString("source"),r.getString("external_id"),r.getString("source_url"),r.getString("title"),r.getString("description"),published,r.getString("country"),r.getString("region"),r.getString("contract_evidence"),decision,r.getString("source_mode"),List.copyOf(reasons),asOf,r.getString("contact_capture_state"));
    }
    @Transactional
    public Run discover(WorkspacePrincipal p,String source,String keyword,int limit){
        if(!Set.of("OWNER","OPERATOR").contains(p.role()))throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        if(source==null||!Set.of("DEMO","APPROVED").contains(source)||keyword==null||keyword.isBlank()||keyword.length()>120||limit<1||limit>100)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid discovery request");
        if(!((p.workspaceMode().equals("DEMO")&&source.equals("DEMO"))||(p.workspaceMode().equals("AUTHORIZED_TEST")&&source.equals("APPROVED"))))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Source mode mismatch");
        // Serialize discovery writes per workspace; database constraints also prevent duplicate source IDs.
        jdbc.queryForObject("SELECT id FROM workspaces WHERE id=? FOR UPDATE",UUID.class,p.workspaceId());
        Instant now=clock.instant(); UUID run=UUID.randomUUID();
        jdbc.update("INSERT INTO discovery_runs(id,workspace_id,actor_id,source,query,clock_at,status) VALUES(?,?,?,?,?,?,'RUNNING')",run,p.workspaceId(),p.userId(),source,keyword.trim(),utc(now));
        var provider=providers.get(source);
        if(provider instanceof ApprovedFeedSource feed&&!feed.workspaceId.equals(p.workspaceId())){finish(p,run,"FAILED","SOURCE_NOT_CONFIGURED");return readRun(p,run);}
        if(provider==null){finish(p,run,"FAILED","SOURCE_NOT_CONFIGURED");return readRun(p,run);}
        List<JobSourcePort.SourcePost> records;
        try{records=provider.search(keyword.trim(),limit,now);if(records==null||records.size()>limit)throw new IllegalStateException("Invalid provider result");}
        catch(RuntimeException e){finish(p,run,"FAILED","SOURCE_UNAVAILABLE");return readRun(p,run);}
        return persist(p,source,run,now,records);
    }
    /** Import only source-authorized records into an enrolled, non-public workspace. */
    @Transactional
    public Run importApproved(WorkspacePrincipal p,Boolean permissionConfirmed,List<JobSourcePort.SourcePost> records){
        if(!"AUTHORIZED_TEST".equals(p.workspaceMode())||!"OWNER".equals(p.role()))throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        if(!Boolean.TRUE.equals(permissionConfirmed)||records==null||records.isEmpty()||records.size()>50)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Source permission and 1–50 records required");
        Set<String> ids=new HashSet<>();
        for(var post:records){
            if(!valid(post)||post.sourceUrl()==null||post.publishedAt()==null||!ids.add(post.externalId()))
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Each record requires unique source ID, HTTPS evidence and publication time");
            var uri=java.net.URI.create(post.sourceUrl());
            String host=uri.getHost().toLowerCase(Locale.ROOT);
            if(host.equals("localhost")||host.endsWith(".invalid")||host.endsWith(".test")||host.endsWith(".example")||host.equals("example.com")||host.endsWith(".example.com"))
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Synthetic source not permitted in authorized import");
        }
        jdbc.queryForObject("SELECT id FROM workspaces WHERE id=? FOR UPDATE",UUID.class,p.workspaceId());
        if(!Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM memberships m JOIN workspaces w ON w.id=m.workspace_id WHERE m.workspace_id=? AND m.user_id=? AND m.role='OWNER' AND w.mode='AUTHORIZED_TEST')",Boolean.class,p.workspaceId(),p.userId())))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        Instant now=clock.instant();UUID run=UUID.randomUUID();
        jdbc.update("INSERT INTO discovery_runs(id,workspace_id,actor_id,source,query,clock_at,status) VALUES(?,?,?,'APPROVED','Authorized record import',?,'RUNNING')",run,p.workspaceId(),p.userId(),utc(now));
        return persist(p,"APPROVED",run,now,records);
    }
    private Run persist(WorkspacePrincipal p,String source,UUID run,Instant now,List<JobSourcePort.SourcePost> records){
        int invalid=0;
        Set<String> seen=new HashSet<>();
        for(var post:records){
            if(!valid(post)||!seen.add(post.externalId())){invalid++;continue;}
            var decision=policy.classify(post,now);
            String reasons=String.join(",",decision.reasons());
            UUID jobId=jdbc.queryForObject("""
                INSERT INTO jobs(id,workspace_id,source,external_id,source_url,title,description,published_at,country,region,contract_evidence,source_mode,last_seen_at,classification,reason_codes)
                VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                ON CONFLICT(workspace_id,source,external_id) DO UPDATE SET
                  source_url=EXCLUDED.source_url,title=EXCLUDED.title,description=EXCLUDED.description,published_at=EXCLUDED.published_at,
                  country=EXCLUDED.country,region=EXCLUDED.region,contract_evidence=EXCLUDED.contract_evidence,
                  last_seen_at=EXCLUDED.last_seen_at,
                  updated_at=CASE WHEN ROW(jobs.source_url,jobs.title,jobs.description,jobs.published_at,jobs.country,jobs.region,jobs.contract_evidence,jobs.classification,jobs.reason_codes)
                    IS DISTINCT FROM ROW(EXCLUDED.source_url,EXCLUDED.title,EXCLUDED.description,EXCLUDED.published_at,EXCLUDED.country,EXCLUDED.region,EXCLUDED.contract_evidence,EXCLUDED.classification,EXCLUDED.reason_codes)
                    THEN CURRENT_TIMESTAMP ELSE jobs.updated_at END,
                  version=CASE WHEN ROW(jobs.source_url,jobs.title,jobs.description,jobs.published_at,jobs.country,jobs.region,jobs.contract_evidence,jobs.classification,jobs.reason_codes)
                    IS DISTINCT FROM ROW(EXCLUDED.source_url,EXCLUDED.title,EXCLUDED.description,EXCLUDED.published_at,EXCLUDED.country,EXCLUDED.region,EXCLUDED.contract_evidence,EXCLUDED.classification,EXCLUDED.reason_codes)
                    THEN jobs.version+1 ELSE jobs.version END,
                  classification=EXCLUDED.classification,reason_codes=EXCLUDED.reason_codes
                RETURNING id
                """,UUID.class,UUID.randomUUID(),p.workspaceId(),source,post.externalId(),post.sourceUrl(),post.title(),post.description(),utc(post.publishedAt()),post.country(),post.region(),post.contractEvidence(),p.workspaceMode(),utc(now),decision.status().name(),reasons);
            contacts.capture(p,jobId,post,now);
            jdbc.update("INSERT INTO run_posts(workspace_id,run_id,job_id,decision_snapshot,reasons_snapshot,observed_at) VALUES(?,?,?,?,?,?) ON CONFLICT DO NOTHING",p.workspaceId(),run,jobId,decision.status().name(),reasons,utc(now));
        }
        finish(p,run,invalid==0?"COMPLETED":"PARTIAL",invalid==0?null:"INVALID_SOURCE_RECORD");
        return readRun(p,run);
    }
    private boolean valid(JobSourcePort.SourcePost p){
        if(p==null||p.externalId()==null||p.externalId().isBlank()||p.externalId().length()>160||p.title()==null||p.title().isBlank()||p.title().length()>250||p.description()==null||p.description().length()>12000||p.contractEvidence()==null||p.contractEvidence().length()>250||p.country()!=null&&!p.country().matches("[A-Z]{2}")||p.region()!=null&&p.region().length()>160)return false;
        if(p.sourceUrl()!=null){try{var uri=java.net.URI.create(p.sourceUrl());if(!"https".equals(uri.getScheme())||uri.getHost()==null||uri.getUserInfo()!=null||p.sourceUrl().length()>2048)return false;}catch(IllegalArgumentException ex){return false;}}
        return true;
    }
    private void finish(WorkspacePrincipal p,UUID id,String status,String error){jdbc.update("UPDATE discovery_runs SET status=?,error_code=?,completed_at=CURRENT_TIMESTAMP WHERE workspace_id=? AND id=?",status,error,p.workspaceId(),id);}
    @Transactional(readOnly=true)
    public Run readRun(WorkspacePrincipal p,UUID id){
        var runs=jdbc.query("SELECT id,status,source,clock_at,error_code FROM discovery_runs WHERE workspace_id=? AND id=?",(r,i)->new Run(r.getObject("id",UUID.class),r.getString("status"),r.getString("source"),instant(r,"clock_at"),Map.of(),r.getString("error_code")),p.workspaceId(),id);
        if(runs.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        Run run=runs.getFirst();
        Map<String,Integer> counts=new LinkedHashMap<>();for(String key:List.of("processed","pending","eligible","review","rejected"))counts.put(key,0);
        jdbc.query("SELECT decision_snapshot,count(*) AS n FROM run_posts WHERE workspace_id=? AND run_id=? GROUP BY decision_snapshot",r->{int n=r.getInt("n");counts.put(r.getString("decision_snapshot").toLowerCase(Locale.ROOT),n);counts.merge("processed",n,Integer::sum);},p.workspaceId(),id);
        return new Run(run.id(),run.status(),run.source(),run.clockAt(),counts,run.errorCode());
    }
    @Transactional(readOnly=true)
    public Job readJob(WorkspacePrincipal p,UUID id){
        Instant asOf=clock.instant();
        var jobs=jdbc.query("SELECT * FROM jobs WHERE workspace_id=? AND id=?",(r,i)->job(r,i,asOf),p.workspaceId(),id);
        if(jobs.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return jobs.getFirst();
    }
    @Transactional(readOnly=true)
    public Page list(WorkspacePrincipal p,String keyword,String decision,String cursor,int limit){
        if(limit<1||limit>100||keyword!=null&&keyword.length()>120||decision!=null&&!Set.of("PENDING","ELIGIBLE","REVIEW","REJECTED").contains(decision))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        // Opaque cursor contains only last UUID and a digest of the current query; never grants access.
        String filter=Objects.toString(keyword,"")+"\u001f"+Objects.toString(decision,"");
        String signature=Base64.getUrlEncoder().withoutPadding().encodeToString(filter.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        UUID after=null;
        if(cursor!=null){try{
            String[] parts=new String(Base64.getUrlDecoder().decode(cursor),java.nio.charset.StandardCharsets.UTF_8).split(":",2);
            if(parts.length!=2||!parts[1].equals(signature))throw new IllegalArgumentException();
            after=UUID.fromString(parts[0]);
        }catch(IllegalArgumentException e){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid cursor");}}
        Instant asOf=clock.instant();
        StringBuilder sql=new StringBuilder("SELECT * FROM jobs WHERE workspace_id=?");
        List<Object> args=new ArrayList<>();args.add(p.workspaceId());
        if(keyword!=null&&!keyword.isBlank()){sql.append(" AND position(lower(?) in lower(title || ' ' || description || ' ' || contract_evidence))>0");args.add(keyword.trim());}
        if(decision!=null){
            sql.append(" AND (CASE WHEN classification<>'PENDING' AND (published_at IS NULL OR published_at<? OR published_at>?) THEN 'REJECTED' ELSE classification END)=?");
            args.add(utc(asOf.minus(Duration.ofHours(24))));args.add(utc(asOf));args.add(decision);
        }
        if(after!=null){sql.append(" AND id>?");args.add(after);}
        sql.append(" ORDER BY id LIMIT ?");args.add(limit+1);
        var results=jdbc.query(sql.toString(),(r,i)->job(r,i,asOf),args.toArray());
        String next=null;
        if(results.size()>limit){results=new ArrayList<>(results.subList(0,limit));next=Base64.getUrlEncoder().withoutPadding().encodeToString((results.getLast().id()+":"+signature).getBytes(java.nio.charset.StandardCharsets.UTF_8));}
        return new Page(results,next,asOf);
    }
}

