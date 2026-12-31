package com.jobconnect.ai;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.nio.file.Files;
import java.util.Set;
import java.util.HashSet;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Uses only a process-owned disposable PostgreSQL. No Supabase credentials, no V1 execution. */
@EnabledIfEnvironmentVariable(named = "JOBCONNECT_AI_VECTOR_TEST", matches = "true")
class JobiPgvectorMigrationIntegrationTest {
    @Test void executesReviewedV2OnAnIsolatedPgvectorServerWhenAvailable() throws Exception {
        try (var postgres = EmbeddedPostgres.start()) {
            var datasource = postgres.getPostgresDatabase();
            try (var connection = datasource.getConnection(); var sql = connection.createStatement()) {
                try (var result = sql.executeQuery("SELECT count(*) FROM pg_available_extensions WHERE name='vector'")) {
                    assertTrue(result.next());
                    assumeTrue(result.getInt(1) == 1,
                            "The isolated embedded PostgreSQL has no pgvector extension; full V2 execution is not verified");
                }
                // Minimal isolated parent fixtures for the only business columns referenced by V2.
                // Does not recreate the production schema or execute V1.
                sql.execute("CREATE TABLE public.candidate_profiles (id UUID PRIMARY KEY)");
                sql.execute("CREATE TABLE public.jobs (id UUID PRIMARY KEY)");
            }
            // Execute V2 through Flyway's PostgreSQL script engine without scanning V1.
            var location = Files.createTempDirectory("jobi-v2-test-");
            try {
                Files.copy(JobiMigrationTest.V2, location.resolve(JobiMigrationTest.V2.getFileName()));
                var flyway = Flyway.configure().dataSource(datasource).locations("filesystem:" + location.toAbsolutePath())
                        .baselineOnMigrate(true).baselineVersion("1").cleanDisabled(true).load();
                assertEquals(1, flyway.migrate().migrationsExecuted);
                try (var connection = datasource.getConnection(); var sql = connection.createStatement()) {
                    Set<String> tables = new HashSet<>();
                    try (var result = sql.executeQuery("SELECT tablename FROM pg_tables WHERE schemaname='jobi_ai'")) {
                        while (result.next()) tables.add(result.getString(1));
                    }
                    assertEquals(Set.of("ai_conversations", "ai_turns", "ai_messages", "ai_job_chunks", "ai_index_tasks"), tables);
                    try (var result = sql.executeQuery("SELECT count(*) FROM pg_indexes WHERE schemaname='jobi_ai' AND indexdef LIKE '%USING hnsw%'")) {
                        assertTrue(result.next());
                        assertEquals(1, result.getInt(1));
                    }
                }
            } finally {
                Files.deleteIfExists(location.resolve(JobiMigrationTest.V2.getFileName()));
                Files.deleteIfExists(location);
            }
        }
    }
}
