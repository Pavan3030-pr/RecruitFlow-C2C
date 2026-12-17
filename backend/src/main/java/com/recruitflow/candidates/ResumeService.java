package com.recruitflow.candidates;

import com.recruitflow.identity.WorkspacePrincipal;
import com.recruitflow.outreach.TemplateRenderer;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
import java.sql.*;
import java.time.*;

@Service
public class ResumeService {
    private final JdbcTemplate jdbc;
    private final CandidateService candidates;
    private final Clock clock;
    @org.springframework.beans.factory.annotation.Autowired private org.springframework.beans.factory.ObjectProvider<ResumeAiPrioritizer> ai;
    public ResumeService(JdbcTemplate jdbc,CandidateService candidates,Clock clock){this.jdbc=jdbc;this.candidates=candidates;this.clock=clock;}
    public record Resume(UUID id,String title,String originalText,String contentHash,boolean layoutSource){}
    public record Summary(UUID id,String title,String contentHash){}
    public record Preview(UUID id,UUID jobId,String policyVersion,List<String> required,List<ResumeMatcher.Evidence> matched,List<String> missing,Integer overlapPercent,String output,String outputHash){}
    private record Stored(UUID jobId,long candidateVersion,long jobVersion,String policyVersion,String output,String hash,boolean approved){}
    private void operator(WorkspacePrincipal p){
        if(!Set.of("OWNER","OPERATOR").contains(p.role()))throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        if(!"DEMO".equals(p.workspaceMode())&&!("AUTHORIZED_TEST".equals(p.workspaceMode())&&"OWNER".equals(p.role())))throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Synthetic resume access requires owner");
    }
    private void lock(WorkspacePrincipal p){
        jdbc.queryForObject("SELECT id FROM workspaces WHERE id=? FOR UPDATE",UUID.class,p.workspaceId());
        var roles=jdbc.queryForList("SELECT role FROM memberships WHERE workspace_id=? AND user_id=?",String.class,p.workspaceId(),p.userId());
        if(roles.size()!=1||!roles.getFirst().equals(p.role()))throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }
    private CandidateService.Candidate consent(WorkspacePrincipal p,UUID id){
        var c=candidates.read(p,id);
        if(!c.synthetic()||!"GRANTED".equals(c.consentState()))throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"Synthetic consent required");
        return c;
    }
    private static <T>T one(List<T> rows){if(rows.size()!=1)throw new ResponseStatusException(HttpStatus.NOT_FOUND);return rows.getFirst();}
    private static UUID id(ResultSet r,String key)throws SQLException{return r.getObject(key,UUID.class);}
    private static boolean valid(String text,int max,boolean multiline){
        return text!=null&&!text.isBlank()&&text.length()<=max&&!text.chars().anyMatch(c->Character.isISOControl(c)&&!(multiline&&(c==9||c==10||c==13)));
    }
    private static Resume row(ResultSet r,int n)throws SQLException{
        String original=r.getString("original_text"),hash=r.getString("content_hash");
        return new Resume(id(r,"id"),r.getString("title"),original,hash,!hash.equals(TemplateRenderer.hash(original)));
    }
    @Transactional
    public Resume importDocument(WorkspacePrincipal p,UUID candidate,String title,String format,String data,Boolean syntheticAcknowledged){
        operator(p);
        if(!Boolean.TRUE.equals(syntheticAcknowledged)||!valid(title,120,false))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Synthetic resume acknowledgement and title required");
        consent(p,candidate);
        var source=ResumeLayout.decode(format,data);
        String original=ResumeLayout.text(source);
        if(!valid(original,20000,true))throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"Document text unavailable or invalid");
        return persist(p,candidate,title,original,ResumeLayout.hash(original,source));
    }
    @Transactional
    public Resume upload(WorkspacePrincipal p,UUID candidate,String title,String original,Boolean syntheticAcknowledged){
        operator(p);if(!Boolean.TRUE.equals(syntheticAcknowledged)||!valid(title,120,false)||!valid(original,20000,true))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Synthetic UTF-8 plain text required");
        return persist(p,candidate,title,original,TemplateRenderer.hash(original));
    }
    private Resume persist(WorkspacePrincipal p,UUID candidate,String title,String original,String hash){
        lock(p);consent(p,candidate);
        var existing=jdbc.query("SELECT * FROM resumes WHERE workspace_id=? AND candidate_id=? AND content_hash=?",ResumeService::row,p.workspaceId(),candidate,hash);
        if(!existing.isEmpty())return existing.getFirst();
        if(jdbc.queryForObject("SELECT count(*) FROM resumes WHERE workspace_id=? AND candidate_id=?",Integer.class,p.workspaceId(),candidate)>=20)throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"Resume limit reached");
        UUID id=UUID.randomUUID();
        jdbc.update("INSERT INTO resumes(id,workspace_id,candidate_id,original_text,content_hash,title,created_by) VALUES(?,?,?,?,?,?,?)",id,p.workspaceId(),candidate,original,hash,title.trim(),p.userId());
        return new Resume(id,title.trim(),original,hash,!hash.equals(TemplateRenderer.hash(original)));
    }
    @Transactional(readOnly=true)
    public List<Summary> list(WorkspacePrincipal p,UUID candidate){
        consent(p,candidate);
        return jdbc.query("SELECT id,title,content_hash FROM resumes WHERE workspace_id=? AND candidate_id=? ORDER BY created_at DESC,id LIMIT 20",(r,n)->new Summary(id(r,"id"),r.getString("title"),r.getString("content_hash")),p.workspaceId(),candidate);
    }
    @Transactional(readOnly=true)
    public Resume read(WorkspacePrincipal p,UUID candidate,UUID resume){
        consent(p,candidate);
        return one(jdbc.query("SELECT * FROM resumes WHERE workspace_id=? AND candidate_id=? AND id=?",ResumeService::row,p.workspaceId(),candidate,resume));
    }
    private record Job(String text,long version){}
    private Job job(WorkspacePrincipal p,UUID id){
        return one(jdbc.query("SELECT title,description,version,classification,published_at FROM jobs WHERE workspace_id=? AND id=? AND source_mode=?",(r,n)->{
            var ts=r.getTimestamp("published_at");Instant now=clock.instant();
            if(!"ELIGIBLE".equals(r.getString("classification"))||ts==null||ts.toInstant().isAfter(now)||ts.toInstant().isBefore(now.minus(Duration.ofHours(24))))
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"Current eligible job evidence required");
            return new Job(r.getString("title")+" "+r.getString("description"),r.getLong("version"));
        },p.workspaceId(),id,p.workspaceMode()));
    }
    @Transactional
    public Preview match(WorkspacePrincipal p,UUID candidate,UUID resume,UUID jobId){return match(p,candidate,resume,jobId,false);}
    @Transactional
    public Preview match(WorkspacePrincipal p,UUID candidate,UUID resume,UUID jobId,boolean useAi){
        operator(p);if(jobId==null)throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        lock(p);var c=consent(p,candidate);var r=read(p,candidate,resume);var j=job(p,jobId);
        if(jdbc.queryForObject("SELECT count(*) FROM resume_matches WHERE workspace_id=? AND candidate_id=? AND resume_id=?",Integer.class,p.workspaceId(),candidate,resume)>=50)throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"Match limit reached");
        var m=ResumeMatcher.match(j.text(),r.originalText());String version=ResumeMatcher.VERSION;
        if(useAi){if(!"AUTHORIZED_TEST".equals(p.workspaceMode())||!"OWNER".equals(p.role()))throw new ResponseStatusException(HttpStatus.FORBIDDEN,"AI provider is reserved for the authorized assessment owner");var provider=ai.getIfAvailable();if(provider==null)throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Free-model prioritization not configured");try{m=provider.prioritize(m,r.originalText());version=ResumeAiPrioritizer.VERSION;}catch(RuntimeException ex){throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Free-model result unavailable or invalid; no fallback claimed");}}
        UUID id=UUID.randomUUID();
        String hash=TemplateRenderer.hash(id.toString(),r.contentHash(),jobId.toString(),Long.toString(c.version()),Long.toString(j.version()),version,m.output());
        jdbc.update("""
            INSERT INTO resume_matches(id,workspace_id,candidate_id,resume_id,job_id,candidate_version,job_version,policy_version,matched_skills,missing_skills,required_count,matched_count,output_text,output_hash)
            VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?)
            """,id,p.workspaceId(),candidate,resume,jobId,c.version(),j.version(),version,String.join(",",m.matched().stream().map(ResumeMatcher.Evidence::skill).toList()),String.join(",",m.missing()),m.required().size(),m.matched().size(),m.output(),hash);
        return new Preview(id,jobId,version,m.required(),m.matched(),m.missing(),m.score(),m.output(),hash);
    }
    private Stored stored(WorkspacePrincipal p,UUID candidate,UUID resume,UUID match){
        return one(jdbc.query("SELECT * FROM resume_matches WHERE workspace_id=? AND candidate_id=? AND resume_id=? AND id=?",(r,n)->new Stored(id(r,"job_id"),r.getLong("candidate_version"),r.getLong("job_version"),r.getString("policy_version"),r.getString("output_text"),r.getString("output_hash"),r.getTimestamp("approved_at")!=null),p.workspaceId(),candidate,resume,match));
    }
    private void current(WorkspacePrincipal p,UUID candidate,UUID resume,UUID match,Stored m){
        var c=consent(p,candidate);var r=read(p,candidate,resume);var j=job(p,m.jobId());
        if(c.version()!=m.candidateVersion()||j.version()!=m.jobVersion()||!m.hash().equals(TemplateRenderer.hash(match.toString(),r.contentHash(),m.jobId().toString(),Long.toString(c.version()),Long.toString(j.version()),m.policyVersion(),m.output())))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Resume match evidence changed");
    }
    @Transactional
    public void approve(WorkspacePrincipal p,UUID candidate,UUID resume,UUID match,String hash){
        operator(p);lock(p);var m=stored(p,candidate,resume,match);current(p,candidate,resume,match,m);
        if(!m.hash().equals(hash))throw new ResponseStatusException(HttpStatus.CONFLICT,"Exact preview confirmation required");
        if(!m.approved())jdbc.update("UPDATE resume_matches SET approved_at=CURRENT_TIMESTAMP,approved_by=? WHERE workspace_id=? AND candidate_id=? AND resume_id=? AND id=?",p.userId(),p.workspaceId(),candidate,resume,match);
    }
    @Transactional
    public String export(WorkspacePrincipal p,UUID candidate,UUID resume,UUID match){
        operator(p);lock(p);var m=stored(p,candidate,resume,match);current(p,candidate,resume,match,m);
        if(!m.approved())throw new ResponseStatusException(HttpStatus.CONFLICT,"Preview approval required");
        return m.output();
    }
    @Transactional
    public ResumeLayout.Export exportLayout(WorkspacePrincipal p,UUID candidate,UUID resume,UUID match,String format,String data){
        operator(p);lock(p);var m=stored(p,candidate,resume,match);current(p,candidate,resume,match,m);
        if(!m.approved())throw new ResponseStatusException(HttpStatus.CONFLICT,"Preview approval required");
        var original=read(p,candidate,resume);
        if(!original.layoutSource())throw new ResponseStatusException(HttpStatus.CONFLICT,"Original document not imported");
        var source=ResumeLayout.decode(format,data);
        if(!original.contentHash().equals(ResumeLayout.hash(original.originalText(),source)))throw new ResponseStatusException(HttpStatus.CONFLICT,"Select the exact original file used for this resume");
        return ResumeLayout.append(source,original.originalText(),m.output());
    }
    @Transactional
    public void delete(WorkspacePrincipal p,UUID candidate,UUID resume){
        operator(p);lock(p);candidates.read(p,candidate);
        if(jdbc.update("DELETE FROM resumes WHERE workspace_id=? AND candidate_id=? AND id=?",p.workspaceId(),candidate,resume)!=1)throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
