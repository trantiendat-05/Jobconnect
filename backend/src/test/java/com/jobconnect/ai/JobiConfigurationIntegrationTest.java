package com.jobconnect.ai;

import com.google.genai.Client;
import com.google.genai.types.HttpOptions;
import com.google.genai.types.HttpRetryOptions;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.ai.google.genai.text.GoogleGenAiTextEmbeddingModel;
import org.springframework.ai.google.genai.text.GoogleGenAiTextEmbeddingOptions;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;

/** Real Spring configuration + real SDK HTTP serialization against an isolated loopback server. */
class JobiConfigurationIntegrationTest {
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    org.springframework.ai.model.google.genai.autoconfigure.chat.GoogleGenAiChatAutoConfiguration.class,
                    org.springframework.ai.model.google.genai.autoconfigure.embedding.GoogleGenAiTextEmbeddingAutoConfiguration.class))
            .withUserConfiguration(JobiModelConfiguration.class)
            .withPropertyValues("spring.ai.model.chat=none", "spring.ai.model.embedding.text=none");

    @Test void disabledFeatureNeedsNeitherCredentialsDatabaseNorAiBeans() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).doesNotHaveBean(Client.class);
            assertThat(context).doesNotHaveBean(GoogleGenAiChatModel.class);
            assertThat(context).doesNotHaveBean(GoogleGenAiTextEmbeddingModel.class);
        });
    }

    @Test void enabledWithoutKeyFailsWithRedactedConfigurationError() {
        runner.withPropertyValues("jobconnect.ai.enabled=true", "jobconnect.ai.free-tier-confirmed=true")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test void sdkCreatesModelsAndSendsCorrectChatAndEmbeddingRequests() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        List<String> requests = new CopyOnWriteArrayList<>();
        AtomicInteger calls = new AtomicInteger();
        server.createContext("/", exchange -> {
            calls.incrementAndGet();
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            requests.add(exchange.getRequestURI().getPath() + " " + body);
            boolean embedding = exchange.getRequestURI().getPath().toLowerCase(java.util.Locale.ROOT).contains("embedcontent");
            String response = embedding
                    ? "{\"embeddings\":[{\"values\":[" + "0.1,".repeat(767) + "0.1]}]}"
                    : "{\"modelVersion\":\"gemini-3.5-flash-lite\",\"candidates\":[{\"content\":{\"role\":\"model\",\"parts\":[{\"text\":\"Xin chào từ Jobi\"}]},\"finishReason\":\"STOP\"}],\"usageMetadata\":{\"promptTokenCount\":5,\"candidatesTokenCount\":6,\"totalTokenCount\":11}}";
            byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        try {
            runner.withPropertyValues("jobconnect.ai.enabled=true", "jobconnect.ai.api-key=loopback-only-test-key",
                            "jobconnect.ai.free-tier-confirmed=true", "jobconnect.ai.turns-per-day=12",
                            "jobconnect.ai.retrieval-top-k=3")
                    .withBean("jobiGenAiClient", Client.class, () -> Client.builder().apiKey("loopback-only-test-key")
                            .vertexAI(false).httpOptions(HttpOptions.builder()
                                    .baseUrl("http://127.0.0.1:" + server.getAddress().getPort()).timeout(3000)
                                    .retryOptions(HttpRetryOptions.builder().attempts(1).build()).build()).build())
                    .run(context -> {
                        assertThat(context).hasNotFailed();
                        assertEquals(0, calls.get(), "Bean creation must not call the provider");
                        var settings = context.getBean(JobiAiProperties.class);
                        assertEquals(12, settings.getTurnsPerDay());
                        assertEquals(3, settings.getRetrievalTopK());
                        assertNotNull(context.getBean(GoogleGenAiChatModel.class));
                        String text = context.getBean(ChatClient.class).prompt().user("Chào Jobi").call().content();
                        assertEquals("Xin chào từ Jobi", text);
                        var embeddings = context.getBean(JobiGeminiEmbeddingModel.class);
                        var document = embeddings.call(new EmbeddingRequest(List.of("Việc làm Java tại Hà Nội"),
                                GoogleGenAiTextEmbeddingOptions.builder().taskType(GoogleGenAiTextEmbeddingOptions.TaskType.RETRIEVAL_DOCUMENT).build()));
                        assertEquals(768, document.getResult().getOutput().length);
                        var query = embeddings.call(new EmbeddingRequest(List.of("Tìm việc Java"),
                                GoogleGenAiTextEmbeddingOptions.builder().taskType(GoogleGenAiTextEmbeddingOptions.TaskType.RETRIEVAL_QUERY).build()));
                        assertEquals(768, EmbeddingVectorValidator.normalize(query.getResult().getOutput(), 768).length);
                        assertEquals(3, calls.get());
                        assertTrue(requests.get(0).contains("gemini-3.5-flash-lite"));
                        assertTrue(requests.get(0).contains("tiếng Việt"));
                        assertTrue(requests.get(1).contains("RETRIEVAL_DOCUMENT"));
                        assertTrue(requests.get(2).contains("RETRIEVAL_QUERY"));
                        assertTrue(requests.get(1).contains("768"));
                    });
        } finally {
            server.stop(0);
        }
    }
}
