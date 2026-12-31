package com.jobconnect.ai;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.*;

/** Explicit opt-in: SELECT-only catalog/public knowledge probes; no Spring, Hibernate, Flyway or Gemini calls. */
@EnabledIfEnvironmentVariable(named = "JOBCONNECT_AI_DATABASE_CHECK", matches = "true")
class JobiSupabaseReadOnlyTest {
    @Test
    void verifiesSearchRankingDiagnosticsAndExistingVectorQueriesReadOnly() throws Exception {
        Properties env=AiTestEnvironment.load(),connection=new Properties();
        connection.setProperty("user",AiTestEnvironment.required(env,"SUPABASE_DB_USERNAME"));
        connection.setProperty("password",AiTestEnvironment.required(env,"SUPABASE_DB_PASSWORD"));
        connection.setProperty("connectTimeout","10");connection.setProperty("socketTimeout","15");
        connection.setProperty("options","-c default_transaction_read_only=on");
        try(var database=DriverManager.getConnection(AiTestEnvironment.required(env,"SUPABASE_DB_URL"),connection)){
            database.setReadOnly(true);database.setAutoCommit(false);
            try{
                var jdbc=new org.springframework.jdbc.core.JdbcTemplate(new org.springframework.jdbc.datasource.SingleConnectionDataSource(database,true));
                jdbc.setQueryTimeout(10);
                assertEquals("on",jdbc.queryForObject("SHOW transaction_read_only",String.class));
                var repository=new JobiKnowledgeRepository(new org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate(jdbc),new com.fasterxml.jackson.databind.ObjectMapper().findAndRegisterModules());
                var now=java.time.Instant.now();var filters=JobiDtos.Filters.empty();
                var ids=repository.lexical(filters,java.util.List.of("Java"),5,now);
                assertTrue(ids.size()<=5);assertEquals(ids.size(),new java.util.HashSet<>(ids).size());
                assertTrue(repository.load(ids).stream().allMatch(j->j.isPublic(now)),"Only public jobs may be returned");
                var coverage=repository.coverage(filters,JobiDocumentBuilder.INDEX_VERSION,null,now);
                assertTrue(coverage.indexed()>=0&&coverage.indexed()<=coverage.eligible());
                var possible=repository.relaxations(java.util.Map.of(JobiQueryPlanner.Field.QUERY,filters),null,now);
                assertEquals(coverage.eligible()>0,possible.contains(JobiQueryPlanner.Field.QUERY));
                var stored=jdbc.queryForList("SELECT v.embedding::text FROM jobi_ai.ai_job_chunks v JOIN public.jobs j ON j.id=v.job_id WHERE v.index_version=? AND j.status='OPEN' AND j.expires_at>now() LIMIT 1",String.class,JobiDocumentBuilder.INDEX_VERSION);
                boolean vectorChecked=!stored.isEmpty();
                if(vectorChecked){
                    String[] values=stored.get(0).substring(1,stored.get(0).length()-1).split(",");assertEquals(768,values.length);
                    float[] vector=new float[values.length];for(int i=0;i<values.length;i++)vector[i]=Float.parseFloat(values[i]);
                    var matches=repository.semantic(vector,filters,JobiDocumentBuilder.INDEX_VERSION,5,now);
                    assertFalse(matches.isEmpty());assertTrue(repository.load(matches).stream().allMatch(j->j.isPublic(now)));
                }
                System.out.println("JOBI SEARCH READONLY: SQL=OK, diagnostics=OK, existingVectorQuery="+vectorChecked+", indexedJobs="+coverage.indexed()+"/"+coverage.eligible()+", keywordResults="+ids.size()+"; no Gemini call, no writes, no credentials logged.");
            }finally{database.rollback();}
        }catch(SQLException failure){fail("Read-only search probe failed; SQLState="+failure.getSQLState()+". Connection details suppressed.");}
        catch(RuntimeException failure){fail("Read-only search probe failed; provider/database details suppressed.");}
    }
    @Test
    void inspectsPgvectorWithoutChangingSupabase() throws Exception {
        Properties env = AiTestEnvironment.load();
        Properties connection = new Properties();
        connection.setProperty("user", AiTestEnvironment.required(env, "SUPABASE_DB_USERNAME"));
        connection.setProperty("password", AiTestEnvironment.required(env, "SUPABASE_DB_PASSWORD"));
        connection.setProperty("connectTimeout", "10");
        connection.setProperty("socketTimeout", "15");
        connection.setProperty("options", "-c default_transaction_read_only=on");
        try (var database = DriverManager.getConnection(AiTestEnvironment.required(env, "SUPABASE_DB_URL"), connection)) {
            database.setReadOnly(true);
            database.setAutoCommit(false);
            try (var statement = database.createStatement()) {
                statement.setQueryTimeout(10);
                try (var result = statement.executeQuery("SHOW transaction_read_only")) {
                    assertTrue(result.next());
                    assertEquals("on", result.getString(1), "Probe transaction must be read-only");
                }
                try (var result = statement.executeQuery("SELECT default_version, installed_version FROM pg_available_extensions WHERE name = 'vector'")) {
                    assertTrue(result.next(), "pgvector is not available on this PostgreSQL server");
                    System.out.println("JOBI DATABASE: connection=OK, readOnly=true, pgvectorAvailable=true, installed="
                            + (result.getString(2) != null) + ", availableVersion=" + result.getString(1));
                }
                try (var result = statement.executeQuery("SELECT e.extversion, n.nspname FROM pg_extension e JOIN pg_namespace n ON n.oid=e.extnamespace WHERE e.extname='vector'")) {
                    if (result.next()) System.out.println("JOBI PGVECTOR: version=" + result.getString(1) + ", extensionSchema=" + result.getString(2));
                    else System.out.println("JOBI PGVECTOR: not installed; enabling extension must wait for migration approval.");
                }
                try (var result = statement.executeQuery("SELECT count(*) FROM pg_tables WHERE schemaname='jobi_ai'")) {
                    assertTrue(result.next());
                    System.out.println("JOBI AI TABLES currently present=" + result.getInt(1));
                }
            } finally {
                database.rollback();
            }
        } catch (SQLException failure) {
            fail("Read-only PostgreSQL probe failed; SQLState=" + failure.getSQLState()
                    + ". Connection details and remote error suppressed.");
        }
    }
}
