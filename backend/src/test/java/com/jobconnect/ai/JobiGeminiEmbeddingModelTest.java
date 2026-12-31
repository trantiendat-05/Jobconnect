package com.jobconnect.ai;

import com.google.genai.Client;
import org.junit.jupiter.api.Test;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.google.genai.text.GoogleGenAiTextEmbeddingOptions;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class JobiGeminiEmbeddingModelTest {
    private JobiGeminiEmbeddingModel model(Client client) {
        var settings = new JobiAiProperties();
        settings.setApiKey("unit-test-only");
        settings.setFreeTierConfirmed(true);
        return new JobiGeminiEmbeddingModel(client, settings);
    }

    @Test void dimensionsNeverCauseAProviderCall() {
        Client client = mock(Client.class);
        assertEquals(768, model(client).dimensions());
        verifyNoInteractions(client);
    }

    @Test void refusesModelOrDimensionOverrideBeforeCallingProvider() {
        Client client = mock(Client.class);
        var model = model(client);
        assertThrows(IllegalArgumentException.class, () -> model.call(new EmbeddingRequest(List.of("text"),
                GoogleGenAiTextEmbeddingOptions.builder().model("unreviewed-provider-model").build())));
        assertThrows(IllegalArgumentException.class, () -> model.call(new EmbeddingRequest(List.of("text"),
                GoogleGenAiTextEmbeddingOptions.builder().dimensions(3072).build())));
        verifyNoInteractions(client);
    }

    @Test void refusesEmptyAndUnsupportedTaskRequests() {
        Client client = mock(Client.class);
        var model = model(client);
        assertThrows(IllegalArgumentException.class, () -> model.call(new EmbeddingRequest(List.of(" "), null)));
        assertThrows(IllegalArgumentException.class, () -> model.call(new EmbeddingRequest(List.of("text"),
                GoogleGenAiTextEmbeddingOptions.builder()
                        .taskType(GoogleGenAiTextEmbeddingOptions.TaskType.CLASSIFICATION).build())));
        verifyNoInteractions(client);
    }
}
