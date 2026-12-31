package com.jobconnect.ai;

import com.jobconnect.ai.JobiDtos.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.*;

@Repository
@ConditionalOnProperty(prefix="jobconnect.ai",name="enabled",havingValue="true")
public class JobiIndexRepository {
    private final NamedParameterJdbcTemplate sql;private final Clock clock;private final JobiKnowledgeRepository knowledge;
    public JobiIndexRepository(NamedParameterJdbcTemplate sql,Clock clock,JobiKnowledgeRepository knowledge){this.sql=sql;this.clock=clock;this.knowledge=knowledge;}
    public Map<UUID,Set<String>> trackedSources(Collection<UUID> ids){
        Map<UUID,Set<String>> result=new HashMap<>();
        if(ids.isEmpty())return result;
        sql.query("""
            SELECT job_id,source_fingerprint FROM jobi_ai.ai_job_chunks
              WHERE index_version=:version AND job_id IN (:ids)
            UNION
            SELECT job_id,source_fingerprint FROM jobi_ai.ai_index_tasks
              WHERE index_version=:version AND job_id IN (:ids) AND status IN ('PENDING','PROCESSING','RETRY')
            """,Map.of("ids",ids,"version",JobiDocumentBuilder.INDEX_VERSION),
            r->{result.computeIfAbsent(r.getObject(1,UUID.class),key->new HashSet<>()).add(r.getString(2));});
        return result;
    }
    @Transactional public boolean enqueueSnapshot(JobSnapshot job,String fingerprint){
        if(currentFingerprint(job.id(),fingerprint))return false;
        return sql.update("""
            INSERT INTO jobi_ai.ai_index_tasks(id,job_id,index_version,source_fingerprint,status,next_attempt_at,created_at,updated_at)
            SELECT :id,:job,:version,:fingerprint,'PENDING',:now,:now,:now
            WHERE NOT EXISTS(SELECT 1 FROM jobi_ai.ai_index_tasks WHERE job_id=:job AND index_version=:version AND source_fingerprint=:fingerprint AND status='FAILED')
            ON CONFLICT(job_id,index_version,source_fingerprint) WHERE status IN('PENDING','PROCESSING','RETRY') DO NOTHING
            """,Map.of("id",UUID.randomUUID(),"job",job.id(),"version",JobiDocumentBuilder.INDEX_VERSION,"fingerprint",fingerprint,"now",Timestamp.from(clock.instant())))>0;
    }
    @Transactional public boolean reuseUnchangedContent(IndexTask task,IndexedDocument document){
        var p=new HashMap<String,Object>(Map.of("job",task.jobId(),"version",JobiDocumentBuilder.INDEX_VERSION,"fingerprint",document.fingerprint(),"id",task.id(),"token",task.leaseToken(),"now",Timestamp.from(clock.instant())));
        var current=sql.queryForList("SELECT id FROM jobi_ai.ai_index_tasks WHERE id=:id AND lease_token=:token AND status='PROCESSING' AND lease_until>:now FOR UPDATE",p,UUID.class);
        if(current.isEmpty())return true;
        var hashes=sql.queryForList("SELECT content_hash FROM jobi_ai.ai_job_chunks WHERE job_id=:job AND index_version=:version ORDER BY chunk_no",p,String.class);
        if(!hashes.equals(document.chunks().stream().map(JobiText::hash).toList()))return false;
        sql.update("UPDATE jobi_ai.ai_job_chunks SET source_fingerprint=:fingerprint WHERE job_id=:job AND index_version=:version",p);
        sql.update("UPDATE jobi_ai.ai_index_tasks SET status='COMPLETED',lease_token=NULL,lease_until=NULL,updated_at=:now,last_error_code=NULL WHERE id=:id AND lease_token=:token",p);
        return true;
    }
    @Transactional public void invalidate(UUID job){
        var p=Map.of("id",job,"now",Timestamp.from(clock.instant()));
        sql.update("DELETE FROM jobi_ai.ai_job_chunks WHERE job_id=:id",p);
        sql.update("UPDATE jobi_ai.ai_index_tasks SET status='SKIPPED',lease_until=NULL,lease_token=NULL,updated_at=:now WHERE job_id=:id AND status IN('PENDING','PROCESSING','RETRY')",p);
    }
    @Transactional public Optional<IndexTask> claim(){
        Instant now=clock.instant();var p=new HashMap<String,Object>(Map.of("now",Timestamp.from(now),"lease",Timestamp.from(now.plusSeconds(120)),"token",UUID.randomUUID()));
        sql.update("UPDATE jobi_ai.ai_index_tasks SET status=CASE WHEN attempts>=5 THEN 'FAILED' ELSE 'RETRY' END,lease_token=NULL,lease_until=NULL,next_attempt_at=:now,updated_at=:now,last_error_code='LEASE_EXPIRED' WHERE status='PROCESSING' AND lease_until<=:now",p);
        return sql.query("""
            UPDATE jobi_ai.ai_index_tasks SET status='PROCESSING',lease_token=:token,lease_until=:lease,updated_at=:now
            WHERE id=(SELECT id FROM jobi_ai.ai_index_tasks WHERE status IN('PENDING','RETRY') AND next_attempt_at<=:now
              ORDER BY created_at,id FOR UPDATE SKIP LOCKED LIMIT 1)
            RETURNING id,job_id,source_fingerprint,lease_token,attempts
            """,p,(r,n)->new IndexTask(r.getObject(1,UUID.class),r.getObject(2,UUID.class),r.getString(3),r.getObject(4,UUID.class),r.getInt(5))).stream().findFirst();
    }
    @Transactional public boolean publish(IndexTask task,IndexedDocument doc,List<float[]> vectors){
        if(vectors.size()!=doc.chunks().size())throw new IllegalArgumentException("Embedding/chunk count mismatch");
        var p=new HashMap<String,Object>(Map.of("id",task.id(),"token",task.leaseToken(),"now",Timestamp.from(clock.instant()),"job",task.jobId(),"version",JobiDocumentBuilder.INDEX_VERSION));
        var locked=sql.queryForList("SELECT id FROM jobi_ai.ai_index_tasks WHERE id=:id AND lease_token=:token AND status='PROCESSING' AND lease_until>:now FOR UPDATE",p,UUID.class);
        if(locked.isEmpty())return false;
        sql.update("DELETE FROM jobi_ai.ai_job_chunks WHERE job_id=:job AND index_version=:version",p);
        for(int i=0;i<vectors.size();i++){
            p.put("chunk",UUID.randomUUID());p.put("number",i);p.put("content",doc.chunks().get(i));p.put("hash",JobiText.hash(doc.chunks().get(i)));p.put("fingerprint",doc.fingerprint());p.put("vector",JobiKnowledgeRepository.vectorLiteral(vectors.get(i)));
            sql.update("""
                INSERT INTO jobi_ai.ai_job_chunks(id,job_id,index_version,chunk_no,content,content_hash,source_fingerprint,embedding_model,embedding_dimensions,embedding,embedded_at)
                VALUES(:chunk,:job,:version,:number,:content,:hash,:fingerprint,'gemini-embedding-001',768,CAST(:vector AS %s.vector),:now)
                """.formatted(knowledge.vectorSchema()),p);
        }
        sql.update("UPDATE jobi_ai.ai_index_tasks SET status='COMPLETED',lease_token=NULL,lease_until=NULL,updated_at=:now,last_error_code=NULL WHERE id=:id AND lease_token=:token",p);
        return true;
    }
    @Transactional public void finishTask(IndexTask task,String status,String code,Instant retryAt){
        var p=new HashMap<String,Object>();p.put("id",task.id());p.put("token",task.leaseToken());p.put("status",status);p.put("code",code);p.put("next",Timestamp.from(retryAt));p.put("now",Timestamp.from(clock.instant()));
        sql.update("UPDATE jobi_ai.ai_index_tasks SET status=:status,last_error_code=:code,next_attempt_at=:next,lease_token=NULL,lease_until=NULL,updated_at=:now WHERE id=:id AND lease_token=:token AND status='PROCESSING'",p);
    }
    public boolean currentFingerprint(UUID job,String fingerprint){return Boolean.TRUE.equals(sql.queryForObject("SELECT EXISTS(SELECT 1 FROM jobi_ai.ai_job_chunks WHERE job_id=:id AND index_version=:version AND source_fingerprint=:fingerprint)",Map.of("id",job,"version",JobiDocumentBuilder.INDEX_VERSION,"fingerprint",fingerprint),Boolean.class));}
    public Map<UUID,String> fingerprints(Collection<UUID> ids){
        if(ids.isEmpty())return Map.of();Map<UUID,String> result=new HashMap<>();
        sql.query("SELECT DISTINCT job_id,source_fingerprint FROM jobi_ai.ai_job_chunks WHERE job_id IN(:ids) AND index_version=:version",Map.of("ids",ids,"version",JobiDocumentBuilder.INDEX_VERSION),r->{result.put(r.getObject(1,UUID.class),r.getString(2));});return result;
    }
    public Map<String,Long> statistics(){
        Map<String,Long> out=new LinkedHashMap<>();
        out.put("chunks",sql.queryForObject("SELECT count(*) FROM jobi_ai.ai_job_chunks",Map.of(),Long.class));
        out.put("indexedJobs",sql.queryForObject("SELECT count(DISTINCT job_id) FROM jobi_ai.ai_job_chunks",Map.of(),Long.class));
        out.put("pendingTasks",sql.queryForObject("SELECT count(*) FROM jobi_ai.ai_index_tasks WHERE status IN('PENDING','PROCESSING','RETRY')",Map.of(),Long.class));return out;
    }
}
