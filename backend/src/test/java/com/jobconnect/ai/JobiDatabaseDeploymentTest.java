package com.jobconnect.ai;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;

/** Explicit deployment command, never enabled by ordinary tests. No baseline/repair/clean. */
@EnabledIfEnvironmentVariable(named = "JOBI_DATABASE_OPERATION", matches = "inspect|apply")
class JobiDatabaseDeploymentTest {
    private static final String[] TABLES = {"roles","users","candidate_profiles","employer_profiles","companies",
            "categories","jobs","skills","job_skills","candidate_skills","resumes","applications","saved_jobs","notifications","refresh_tokens"};

    @Test void preflightOrApplyExactlyV2() throws Exception {
        ((Logger) LoggerFactory.getLogger("org.flywaydb")).setLevel(Level.OFF);
        var env = AiTestEnvironment.load();
        String url = AiTestEnvironment.required(env, "SUPABASE_DB_URL");
        Properties props = new Properties();
        props.setProperty("user", AiTestEnvironment.required(env,"SUPABASE_DB_USERNAME"));
        props.setProperty("password", AiTestEnvironment.required(env,"SUPABASE_DB_PASSWORD"));
        props.setProperty("connectTimeout","15");
        props.setProperty("socketTimeout","60");
        Map<String,Long> counts = new TreeMap<>();
        try {
            try(var connection=DriverManager.getConnection(url,props);var sql=connection.createStatement()) {
                connection.setReadOnly(true);connection.setAutoCommit(false);
                try(var r=sql.executeQuery("SHOW server_version")){r.next();System.out.println("DEPLOY PREFLIGHT PostgreSQL version="+r.getString(1));}
                try(var r=sql.executeQuery("SELECT count(*) FROM public.flyway_schema_history WHERE version='1' AND success")){r.next();assertEquals(1,r.getInt(1),"V1 must already be recorded successfully");}
                try(var r=sql.executeQuery("SELECT count(*) FROM public.flyway_schema_history WHERE version <> '1' OR NOT success")){r.next();assertEquals(0,r.getInt(1),"Unexpected history: deployment stopped");}
                try(var r=sql.executeQuery("SELECT count(*) FROM pg_namespace WHERE nspname='jobi_ai'")){r.next();assertEquals(0,r.getInt(1),"AI schema must not already exist");}
                for(String table:TABLES)try(var r=sql.executeQuery("SELECT count(*) FROM public."+table)){r.next();counts.put(table,r.getLong(1));}
                connection.rollback();
            }
            var flyway=Flyway.configure().dataSource(url,props.getProperty("user"),props.getProperty("password"))
                    .locations("classpath:db/migration").defaultSchema("public").schemas("public")
                    .target("2").baselineOnMigrate(false).cleanDisabled(true).outOfOrder(false).validateOnMigrate(true)
                    // V2 is intentionally pending; still validate every applied V1 checksum.
                    .ignoreMigrationPatterns("*:pending").load();
            var validation=flyway.validateWithResult();
            for(var invalid:validation.invalidMigrations)System.out.println("VALIDATION: version="+invalid.version+", code="+invalid.errorDetails.errorCode);
            assertTrue(validation.validationSuccessful,"Flyway validation must accept the applied V1 checksum");
            var pending=flyway.info().pending();assertEquals(1,pending.length,"Only V2 may be pending");
            assertEquals("2",pending[0].getVersion().getVersion());
            System.out.println("DEPLOY PREFLIGHT: V1 checksum/history valid, 15 business tables present, only V2 pending, AI schema absent.");
            if(!"apply".equals(System.getenv("JOBI_DATABASE_OPERATION")))return;
            Path backups=Path.of(".backups");
            assertTrue(Files.isDirectory(backups),"Backup is required before deployment");
            Path manifest;
            try(var files=Files.list(backups)) {manifest=files.filter(p->p.toString().endsWith(".json")).max(java.util.Comparator.comparing(Path::toString)).orElseThrow();}
            var backup=new com.fasterxml.jackson.databind.ObjectMapper().readTree(Files.readString(manifest));
            assertTrue(backup.path("full_database_dump").asBoolean(),"Full database backup required");
            assertEquals(16,backup.path("expected_application_tables_verified").asInt());
            Path archive=backups.resolve(backup.path("archive").asText()).normalize();
            assertTrue(archive.toAbsolutePath().startsWith(backups.toAbsolutePath()));
            assertTrue(Files.getLastModifiedTime(archive).toInstant().isAfter(java.time.Instant.now().minusSeconds(3600)),"Backup must be fresh");
            assertEquals(backup.path("sha256").asText(),java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(archive))),"Backup checksum invalid");
            assertEquals(1,flyway.migrate().migrationsExecuted,"Exactly V2 must execute");
            assertTrue(flyway.validateWithResult().validationSuccessful,"Post-migration Flyway validation failed");
            try(var connection=DriverManager.getConnection(url,props);var sql=connection.createStatement()) {
                connection.setReadOnly(true);connection.setAutoCommit(false);
                for(String table:TABLES)try(var r=sql.executeQuery("SELECT count(*) FROM public."+table)){r.next();assertEquals(counts.get(table).longValue(),r.getLong(1),"Business row counts changed");}
                try(var r=sql.executeQuery("SELECT count(*) FROM pg_tables WHERE schemaname='jobi_ai'")){r.next();assertEquals(5,r.getInt(1));}
                try(var r=sql.executeQuery("SELECT count(*) FROM pg_indexes WHERE schemaname='jobi_ai' AND indexdef LIKE '%USING hnsw%' AND indexdef LIKE '%vector_cosine_ops%'")){r.next();assertEquals(1,r.getInt(1));}
                try(var r=sql.executeQuery("SELECT format_type(a.atttypid,a.atttypmod) FROM pg_attribute a JOIN pg_class c ON c.oid=a.attrelid JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='jobi_ai' AND c.relname='ai_job_chunks' AND a.attname='embedding'")){r.next();assertTrue(r.getString(1).endsWith("vector(768)"));}
                try(var r=sql.executeQuery("SELECT contype,count(*) FROM pg_constraint c JOIN pg_namespace n ON n.oid=c.connamespace WHERE n.nspname='jobi_ai' GROUP BY contype")){
                    Map<String,Integer> actual=new TreeMap<>();while(r.next())actual.put(r.getString(1),r.getInt(2));
                    assertEquals(Map.of("p",5,"f",6,"u",4,"c",22),actual);
                }
                connection.rollback();
            }
            System.out.println("DEPLOY SUCCESS: only V2 executed, pgvector enabled, five AI tables, constraints/HNSW/vector(768) verified, business row counts unchanged.");
        } catch(java.sql.SQLException failure) {fail("Database operation failed; SQLState="+failure.getSQLState()+"; credentials and remote details suppressed");}
        catch(org.flywaydb.core.api.FlywayException failure) {fail("Flyway migration/validation failed; stop without retry/repair. Remote details suppressed.");}
    }
}
