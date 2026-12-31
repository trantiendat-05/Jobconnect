package com.jobconnect.ai;

import com.google.genai.Client;
import com.google.genai.errors.ApiException;
import com.google.genai.types.EmbedContentConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Two tiny provider calls, opt-in only, no database and no personal/recruitment data. */
@EnabledIfEnvironmentVariable(named = "JOBCONNECT_GEMINI_LIVE_TEST", matches = "true")
class JobiGeminiLiveTest {
    @Test
    void checksRealFlashAndMeasuresRealEmbeddingDimensions() throws Exception {
        var env = AiTestEnvironment.load();
        assumeTrue(!env.getProperty("GEMINI_API_KEY", "").isBlank(), "GEMINI_API_KEY is missing; real Gemini test was not performed");
        assumeTrue(Boolean.parseBoolean(env.getProperty("GEMINI_FREE_TIER_CONFIRMED", "false")),
                "Unbilled Free Tier project must be confirmed before real model calls");
        JobiAiProperties settings = new JobiAiProperties();
        settings.setApiKey(env.getProperty("GEMINI_API_KEY").trim());
        settings.setFreeTierConfirmed(true);
        settings.setChatModel(env.getProperty("GEMINI_CHAT_MODEL", settings.getChatModel()));
        settings.setEmbeddingModel(env.getProperty("GEMINI_EMBEDDING_MODEL", settings.getEmbeddingModel()));
        settings.setMaxOutputTokens(256);
        var configuration = new JobiModelConfiguration();
        String phase = "configuration";
        try (Client client = configuration.jobiGenAiClient(settings)) {
            phase = "Flash chat";
            var model = configuration.jobiChatModel(client, settings);
            String text = configuration.jobiChatClient(model).prompt().user("Hãy trả lời ngắn: Xin chào.").call().content();
            assertNotNull(text, "Gemini must return a non-null answer");
            assertFalse(text.isBlank(), "Gemini must return a non-empty answer");
            phase = "embedding dimension measurement";
            var output = client.models.embedContent(settings.getEmbeddingModel(),
                    List.of("Kiểm tra kết nối Jobi, không chứa dữ liệu cá nhân."),
                    EmbedContentConfig.builder().taskType("RETRIEVAL_DOCUMENT")
                            .outputDimensionality(settings.getEmbeddingDimensions()).build());
            var embeddings = output.embeddings().orElseThrow();
            assertEquals(1, embeddings.size(), "Expected one embedding");
            var values = embeddings.get(0).values().orElseThrow();
            assertEquals(settings.getEmbeddingDimensions(), values.size(), "Actual provider dimensions differ from the migration contract");
            float[] raw = new float[values.size()];
            for (int i = 0; i < raw.length; i++) raw[i] = values.get(i);
            EmbeddingVectorValidator.normalize(raw, settings.getEmbeddingDimensions());
            System.out.println("JOBI GEMINI LIVE: chat=OK, embedding=OK, measuredDimensions=" + values.size()
                    + ", response/vector/credentials not logged; no database access.");
        } catch (ApiException failure) {
            fail("Gemini live check failed during " + phase + "; HTTP=" + failure.code()
                    + ". Provider response and credentials suppressed; no automatic retry or billing activation.");
        } catch (RuntimeException failure) {
            fail("Gemini live check failed during " + phase + "; details suppressed to protect credentials.");
        }
    }
}
