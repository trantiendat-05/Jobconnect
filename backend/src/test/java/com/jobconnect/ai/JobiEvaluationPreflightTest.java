package com.jobconnect.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import java.nio.file.*;
import java.sql.*;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/** SELECT-only snapshot for a reproducible evaluation; never starts Spring or calls Gemini. */
@EnabledIfEnvironmentVariable(named="JOBI_EVALUATION_PREFLIGHT",matches="true")
class JobiEvaluationPreflightTest {
    @Test void verifiesTheBackendPositionFixAgainstRealSqlWithoutCallingGemini() throws Exception {
        var env=AiTestEnvironment.load();var properties=new Properties();
        properties.setProperty("user",AiTestEnvironment.required(env,"SUPABASE_DB_USERNAME"));properties.setProperty("password",AiTestEnvironment.required(env,"SUPABASE_DB_PASSWORD"));
        properties.setProperty("options","-c default_transaction_read_only=on");properties.setProperty("connectTimeout","10");properties.setProperty("socketTimeout","20");
        try(var connection=DriverManager.getConnection(AiTestEnvironment.required(env,"SUPABASE_DB_URL"),properties)){
            connection.setReadOnly(true);connection.setAutoCommit(false);
            try{
                var jdbc=new JdbcTemplate(new SingleConnectionDataSource(connection,true));jdbc.setQueryTimeout(12);
                assertEquals("on",jdbc.queryForObject("SHOW transaction_read_only",String.class));
                var json=new ObjectMapper().findAndRegisterModules().disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
                var knowledge=new JobiKnowledgeRepository(new NamedParameterJdbcTemplate(jdbc),json);
                var provider=org.mockito.Mockito.mock(JobiProviderGateway.class);var index=org.mockito.Mockito.mock(JobiIndexRepository.class);
                var documents=new JobiDocumentBuilder(json);var clock=Clock.systemUTC();
                var rag=new JobiRagService(knowledge,documents,index,provider,new JobiAiProperties(),clock);
                var planner=new JobiQueryPlanner(rag,knowledge,documents,clock);
                var input=new JobiDtos.Intent("JOB_SEARCH","Java Backend Fresher ở Đà Nẵng",List.of("Java","backend","Fresher"),"Đà Nẵng",null,null,List.of("Java","backend"),null,null,null,null,null,false);
                var decision=new JobiIntentService.Decision(JobiIntent.JOB_SEARCH,null,JobiIntentService.Action.SEARCH,input);
                var plan=planner.plan("Mình vừa tốt nghiệp, muốn tìm việc lập trình Java backend tại Đà Nẵng. Có tin nào phù hợp không?",null,decision,Optional.empty());
                assertNull(plan.clarification(),"Known position words must not require a nonexistent catalog Skill");
                var ids=knowledge.lexical(plan.state().filters(),plan.state().keywords(),5,Instant.now());
                assertEquals(Set.of(UUID.fromString("8ef29dc5-7acb-3268-bd67-293d1d919318")),new HashSet<>(ids),"The fixed natural-query plan must match the independently labelled real Fresher position");
                assertTrue(knowledge.load(ids).stream().allMatch(j->j.isPublic(Instant.now())));org.mockito.Mockito.verifyNoInteractions(provider,index);
                var report=Map.of("readOnly",true,"providerCalls",0,"matchedJobs",ids.size(),"jobIds",ids,"appliedFilters",plan.state().filters());
                Files.createDirectories(Path.of(".ai-reports"));json.writerWithDefaultPrettyPrinter().writeValue(Path.of(".ai-reports/stage5-position-sql.json").toFile(),report);
                System.out.println("JOBI POSITION SQL READONLY: fixedPlan=OK, matchedJobs="+ids.size()+", providerCalls=0, writes=0.");
            }finally{connection.rollback();}
        }catch(SQLException failure){fail("Position SQL probe unavailable; SQLState="+failure.getSQLState()+"; connection details suppressed.");}
    }
    @Test void snapshotsPublicCorpusAndLocalFreeTierLedger() throws Exception {
        var env=AiTestEnvironment.load();var properties=new Properties();
        properties.setProperty("user",AiTestEnvironment.required(env,"SUPABASE_DB_USERNAME"));
        properties.setProperty("password",AiTestEnvironment.required(env,"SUPABASE_DB_PASSWORD"));
        properties.setProperty("options","-c default_transaction_read_only=on");
        properties.setProperty("connectTimeout","10");properties.setProperty("socketTimeout","20");
        try(var connection=DriverManager.getConnection(AiTestEnvironment.required(env,"SUPABASE_DB_URL"),properties)){
            connection.setReadOnly(true);connection.setAutoCommit(false);
            try{
                var sql=new JdbcTemplate(new SingleConnectionDataSource(connection,true));sql.setQueryTimeout(12);
                assertEquals("on",sql.queryForObject("SHOW transaction_read_only",String.class));
                // Match Boot's ISO-8601 time serialization used by production source fingerprints.
                var json=new ObjectMapper().findAndRegisterModules().disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
                var knowledge=new JobiKnowledgeRepository(new NamedParameterJdbcTemplate(sql),json);
                var ids=sql.queryForList("SELECT id FROM public.jobs WHERE status='OPEN' AND expires_at>now() ORDER BY id",UUID.class);
                var jobs=knowledge.load(ids);var now=Instant.now();
                var since=Timestamp.from(now.atZone(ZoneOffset.UTC).toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant());
                var calls=sql.queryForList("SELECT u->>'kind' AS kind,u->>'status' AS status,count(*) AS count FROM (SELECT model_usage FROM jobi_ai.ai_turns UNION ALL SELECT model_usage FROM jobi_ai.ai_index_tasks)t CROSS JOIN LATERAL jsonb_array_elements(t.model_usage)u WHERE (u->>'startedAt')::timestamptz>=? GROUP BY 1,2 ORDER BY 1,2",since);
                var documents=new JobiDocumentBuilder(json);
                var indexed=new HashMap<UUID,Set<String>>();
                sql.query("SELECT job_id,source_fingerprint FROM jobi_ai.ai_job_chunks WHERE index_version=?",rs->{indexed.computeIfAbsent(rs.getObject(1,UUID.class),key->new HashSet<>()).add(rs.getString(2).trim());},JobiDocumentBuilder.INDEX_VERSION);
                var fresh=new HashSet<UUID>();for(var job:jobs)if(indexed.getOrDefault(job.id(),Set.of()).contains(documents.fingerprint(job)))fresh.add(job.id());
                var result=new LinkedHashMap<String,Object>();result.put("checkedAt",now);result.put("readOnly",true);
                result.put("keyPresent",!env.getProperty("GEMINI_API_KEY","").isBlank());
                result.put("freeTierConfirmed",Boolean.parseBoolean(env.getProperty("GEMINI_FREE_TIER_CONFIRMED","false")));
                result.put("utcDayUsage",calls);result.put("publicJobs",jobs.size());result.put("freshIndexedJobs",fresh.size());
                var limits=new LinkedHashMap<String,Integer>();
                for(var entry:Map.of("JOBI_CHAT_CALLS_PER_DAY",40,"JOBI_EMBEDDING_CALLS_PER_DAY",20,"JOBI_DOCUMENT_CALLS_PER_DAY",15,"JOBI_TURNS_PER_DAY",20).entrySet())limits.put(entry.getKey(),Integer.parseInt(env.getProperty(entry.getKey(),entry.getValue().toString())));
                result.put("configuredLimits",limits);
                var counts=new TreeMap<String,Integer>();
                var tasks=new HashMap<UUID,Map<String,String>>();
                sql.query("""
                    SELECT job_id,source_fingerprint,status,last_error_code FROM jobi_ai.ai_index_tasks
                    WHERE index_version=? ORDER BY created_at
                    """,rs->{tasks.computeIfAbsent(rs.getObject(1,UUID.class),k->new HashMap<>())
                        .put(rs.getString(2).trim(),rs.getString(3)+":"+Objects.toString(rs.getString(4),"-"));},JobiDocumentBuilder.INDEX_VERSION);
                var hashes=new HashMap<UUID,List<String>>();
                sql.query("""
                    SELECT job_id,content_hash FROM jobi_ai.ai_job_chunks WHERE index_version=?
                    ORDER BY job_id,chunk_no
                    """,rs->{hashes.computeIfAbsent(rs.getObject(1,UUID.class),k->new ArrayList<>()).add(rs.getString(2).trim());},JobiDocumentBuilder.INDEX_VERSION);
                for(var job:jobs){
                    var doc=documents.build(job);
                    String queue=tasks.getOrDefault(job.id(),Map.of()).getOrDefault(doc.fingerprint(),"NO_TASK");
                    boolean valid=Set.of(doc.fingerprint()).equals(indexed.get(job.id()))
                        &&doc.chunks().stream().map(JobiText::hash).toList().equals(hashes.get(job.id()));
                    String state=valid?"VALID":queue.startsWith("FAILED:")?"FAILED":indexed.containsKey(job.id())?"STALE":"MISSING";
                    counts.merge(state+"/"+queue,1,Integer::sum);
                }
                counts.put("INELIGIBLE",sql.queryForObject("SELECT count(*) FROM public.jobs WHERE status<>'OPEN' OR expires_at<=now()",Integer.class));
                result.put("indexAudit",counts);
                var tracked=new JobiIndexRepository(new NamedParameterJdbcTemplate(sql),Clock.systemUTC(),knowledge).trackedSources(ids);
                result.put("coveredOrQueued",jobs.stream().filter(job->tracked.getOrDefault(job.id(),Set.of()).contains(documents.fingerprint(job))).count());
                result.put("queue",sql.queryForList("""
                    SELECT status,last_error_code,attempts,count(*) AS jobs,min(next_attempt_at) AS earliest,
                      count(*) FILTER(WHERE lease_until<=now()) AS expired_leases
                    FROM jobi_ai.ai_index_tasks WHERE status IN ('PENDING','RETRY','PROCESSING','FAILED')
                    GROUP BY 1,2,3
                    """));
                if("true".equals(System.getenv("JOBI_AUDIT_ONLY"))){
                    Files.createDirectories(Path.of(".ai-reports"));
                    json.writerWithDefaultPrettyPrinter().writeValue(Path.of(".ai-reports/index-audit.json").toFile(),result);
                    System.out.println("AUDIT "+counts);
                    return;
                }
                result.put("freshIndexedIds",fresh);result.put("jobs",jobs);
                Files.createDirectories(Path.of(".ai-reports"));json.writerWithDefaultPrettyPrinter().writeValue(Path.of(".ai-reports/stage5-preflight.json").toFile(),result);
                System.out.println("JOBI EVALUATION PREFLIGHT: publicJobs="+jobs.size()+", freshIndexedJobs="+fresh.size()+", readOnly=true; snapshot saved without credentials.");
            }finally{connection.rollback();}
        }catch(SQLException failure){fail("Evaluation preflight database unavailable; SQLState="+failure.getSQLState()+"; connection details suppressed.");}
    }
}
