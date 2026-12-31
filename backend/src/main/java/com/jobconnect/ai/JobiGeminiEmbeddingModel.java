package com.jobconnect.ai;

import com.google.genai.Client;
import com.google.genai.types.EmbedContentConfig;
import org.springframework.ai.chat.metadata.EmptyUsage;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.AbstractEmbeddingModel;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.ai.embedding.EmbeddingResponseMetadata;
import org.springframework.ai.google.genai.text.GoogleGenAiTextEmbeddingOptions;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Spring AI EmbeddingModel adapter for the approved Gemini contract.
 * Spring AI 1.1.8's Google adapter does not forward taskType; this adapter does.
 * Uses the same Google SDK/client; no retrieval, indexing or provider retries.
 */
public final class JobiGeminiEmbeddingModel extends AbstractEmbeddingModel {
    private final Client client;
    private final String model;
    private final int dimensions;

    public JobiGeminiEmbeddingModel(Client client, JobiAiProperties settings) {
        settings.validateForUse();
        this.client = client;
        this.model = settings.getEmbeddingModel();
        this.dimensions = settings.getEmbeddingDimensions();
    }

    @Override public int dimensions() { return dimensions; }

    @Override public float[] embed(Document document) { return embed(document.getText()); }

    @Override public EmbeddingResponse call(EmbeddingRequest request) {
        List<String> inputs = request.getInstructions();
        if (inputs == null || inputs.isEmpty() || inputs.size() > 16
                || inputs.stream().anyMatch(value -> value == null || value.isBlank())) {
            throw new IllegalArgumentException("Embedding requires 1 to 16 non-empty texts");
        }
        var task = GoogleGenAiTextEmbeddingOptions.TaskType.RETRIEVAL_DOCUMENT;
        String title = null;
        if (request.getOptions() != null) {
            if (request.getOptions().getModel() != null && !model.equals(request.getOptions().getModel())) {
                throw new IllegalArgumentException("Per-request embedding model changes are forbidden");
            }
            if (request.getOptions().getDimensions() != null && request.getOptions().getDimensions() != dimensions) {
                throw new IllegalArgumentException("Per-request embedding dimensions must match the schema");
            }
            if (request.getOptions() instanceof GoogleGenAiTextEmbeddingOptions options) {
                if (options.getTaskType() != null) task = options.getTaskType();
                title = options.getTitle();
            }
        }
        if (task != GoogleGenAiTextEmbeddingOptions.TaskType.RETRIEVAL_DOCUMENT
                && task != GoogleGenAiTextEmbeddingOptions.TaskType.RETRIEVAL_QUERY) {
            throw new IllegalArgumentException("Only document/query retrieval tasks are supported");
        }
        var config = EmbedContentConfig.builder().taskType(task.name()).outputDimensionality(dimensions);
        if (title != null && task == GoogleGenAiTextEmbeddingOptions.TaskType.RETRIEVAL_DOCUMENT) config.title(title);
        // autoTruncate is not sent: it is not supported by the Gemini Developer API SDK transport.
        var response = client.models.embedContent(model, inputs, config.build());
        var values = response.embeddings().orElseThrow(() -> new IllegalStateException("Provider returned no embeddings"));
        if (values.size() != inputs.size()) throw new IllegalStateException("Provider embedding count does not match the request");
        List<Embedding> embeddings = new ArrayList<>();
        for (int i = 0; i < values.size(); i++) {
            var floats = values.get(i).values().orElseThrow(() -> new IllegalStateException("Provider returned no vector values"));
            float[] raw = new float[floats.size()];
            for (int j = 0; j < raw.length; j++) raw[j] = floats.get(j);
            embeddings.add(new Embedding(EmbeddingVectorValidator.normalize(raw, dimensions), i));
        }
        return new EmbeddingResponse(embeddings, new EmbeddingResponseMetadata(model, new EmptyUsage(),
                Map.of("usageKnown", false, "taskType", task.name(), "normalized", true)));
    }
}
