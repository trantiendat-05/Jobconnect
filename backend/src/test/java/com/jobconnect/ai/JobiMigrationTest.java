package com.jobconnect.ai;

import org.flywaydb.core.api.configuration.ClassicConfiguration;
import org.flywaydb.core.internal.parser.ParsingContext;
import org.flywaydb.core.internal.resource.StringResource;
import org.flywaydb.database.postgresql.PostgreSQLParser;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/** Parser/manifest checks only: deliberately does not claim to execute pgvector SQL. */
class JobiMigrationTest {
    static final Path V2 = Path.of("src/main/resources/db/migration/V2__create_jobi_ai_infrastructure.sql");

    @Test void flywayPostgresParserAcceptsTransactionalScriptAndExactlyFiveTables() throws Exception {
        var parser = new PostgreSQLParser(new ClassicConfiguration(), new ParsingContext());
        List<String> statements = new ArrayList<>();
        try (var iterator = parser.parse(new StringResource(Files.readString(V2)))) {
            while (iterator.hasNext()) {
                var statement = iterator.next();
                assertTrue(statement.canExecuteInTransaction(), "AI migration must be atomic");
                statements.add(statement.getSql());
            }
        }
        assertTrue(statements.size() > 15);
        String sql = Files.readString(V2);
        var tables = Pattern.compile("(?im)^CREATE TABLE jobi_ai\\.(\\w+)").matcher(sql).results()
                .map(match -> match.group(1)).toList();
        assertEquals(List.of("ai_conversations", "ai_turns", "ai_messages", "ai_job_chunks", "ai_index_tasks"), tables);
        assertFalse(Pattern.compile("(?im)^\\s*(DROP|TRUNCATE|DELETE|INSERT|ALTER TABLE public\\.)\\b").matcher(sql).find());
        assertFalse(Pattern.compile("(?i)UUID\\s+[^,\\n]*DEFAULT").matcher(sql).find());
    }

    @Test void preservesQuotaWhenHistoryIsDeletedAndKeepsCorrectVectorContract() throws Exception {
        String sql = Files.readString(V2);
        assertTrue(sql.contains("ON DELETE SET NULL"));
        assertTrue(sql.contains("idx_ai_turns_candidate_started"));
        assertTrue(sql.contains("conversation_id IS NULL AND request_hash IS NULL AND filters = '{}'::JSONB"));
        assertTrue(sql.contains("VECTOR(768) NOT NULL"));
        assertTrue(sql.contains("USING hnsw (embedding vector_cosine_ops)"));
        assertFalse(Pattern.compile("(?is)CREATE\\s+INDEX[^;]*WHERE[^;]*now\\(").matcher(sql).find());
    }

    @Test void originalV1RemainsByteForByteUnchanged() throws Exception {
        byte[] bytes = Files.readAllBytes(Path.of("src/main/resources/db/migration/V1__create_jobconnect_schema.sql"));
        assertEquals("9320c7b56e6c0619f882c288a6c4159182097b4ba56daba741118f6de5ffb61a",
                HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)));
    }
}
