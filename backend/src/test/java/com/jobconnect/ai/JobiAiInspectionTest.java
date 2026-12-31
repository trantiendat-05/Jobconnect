package com.jobconnect.ai;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import java.sql.DriverManager;
import java.util.Properties;

/** Redacted operational metrics. No prompts, candidate identifiers or business rows are printed. */
@EnabledIfEnvironmentVariable(named="JOBI_AI_INSPECT",matches="true")
class JobiAiInspectionTest {
    @Test void inspectOnlyOperationalMetrics()throws Exception{
        var env=AiTestEnvironment.load();var props=new Properties();props.setProperty("user",env.getProperty("SUPABASE_DB_USERNAME"));props.setProperty("password",env.getProperty("SUPABASE_DB_PASSWORD"));props.setProperty("connectTimeout","10");
        try(var connection=DriverManager.getConnection(env.getProperty("SUPABASE_DB_URL"),props);var sql=connection.createStatement()){
            connection.setReadOnly(true);connection.setAutoCommit(false);
            try(var r=sql.executeQuery("SELECT status,COALESCE(failure_code,'NONE'),count(*) FROM jobi_ai.ai_turns GROUP BY status,failure_code ORDER BY status")){while(r.next())System.out.println("AI TURNS status="+r.getString(1)+", failure="+r.getString(2)+", count="+r.getInt(3));}
            try(var r=sql.executeQuery("SELECT u->>'kind',u->>'status',count(*),max(u->>'durationMs') FROM(SELECT model_usage FROM jobi_ai.ai_turns UNION ALL SELECT model_usage FROM jobi_ai.ai_index_tasks)t CROSS JOIN LATERAL jsonb_array_elements(t.model_usage)u GROUP BY 1,2")){while(r.next())System.out.println("AI CALLS kind="+r.getString(1)+", status="+r.getString(2)+", count="+r.getInt(3)+", maxRecordedDurationMs="+r.getString(4));}
            try(var r=sql.executeQuery("SELECT count(*) FROM jobi_ai.ai_conversations")){r.next();System.out.println("AI remaining conversations="+r.getInt(1));}
            try(var r=sql.executeQuery("SELECT count(*),count(DISTINCT job_id),min(extensions.vector_dims(embedding)),max(extensions.vector_dims(embedding)) FROM jobi_ai.ai_job_chunks")){r.next();System.out.println("AI INDEX chunks="+r.getInt(1)+", indexedJobs="+r.getInt(2)+", dimensions="+r.getInt(3)+".."+r.getInt(4));}
            try(var r=sql.executeQuery("SELECT status,count(*) FROM jobi_ai.ai_index_tasks GROUP BY status ORDER BY status")){while(r.next())System.out.println("AI QUEUE status="+r.getString(1)+", count="+r.getInt(2));}
            try(var r=sql.executeQuery("SELECT count(*) FROM public.jobs WHERE status='OPEN' AND expires_at>now()")){r.next();System.out.println("AI eligible business jobs="+r.getInt(1));}
            try(var r=sql.executeQuery("SELECT version,success FROM public.flyway_schema_history WHERE version IS NOT NULL ORDER BY installed_rank")){while(r.next())System.out.println("AI Flyway version="+r.getString(1)+", success="+r.getBoolean(2));}
            connection.rollback();
        }catch(java.sql.SQLException e){throw new AssertionError("AI metrics inspection failed; SQLState="+e.getSQLState());}
    }
}
