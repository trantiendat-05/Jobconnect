package com.jobconnect.ai;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.Set;

/** No generated toString: API credentials must never appear in diagnostic output. */
@ConfigurationProperties(prefix = "jobconnect.ai")
public class JobiAiProperties {
    private boolean enabled;
    private boolean freeTierConfirmed;
    private String apiKey = "";
    private String chatModel = "gemini-3.5-flash-lite";
    private String embeddingModel = "gemini-embedding-001";
    private int embeddingDimensions = 768;
    private int turnsPerDay = 20;
    private int retrievalTopK = 5;
    private int historyRetentionDays = 30;
    private int requestTimeoutSeconds = 25;
    private int maxOutputTokens = 1200;
    private boolean indexerEnabled;
    private int embeddingCallsPerDay = 20;
    private int documentCallsPerDay = 15;
    private int chatCallsPerDay = 40;
    private int providerCallsPerMinute = 5;

    public void validateForUse() {
        if (apiKey == null || apiKey.isBlank()) throw new IllegalStateException("GEMINI_API_KEY is required when Jobi AI is enabled");
        if (!freeTierConfirmed) throw new IllegalStateException("Confirm an unbilled Gemini Free Tier project before enabling Jobi AI");
        if (!Set.of("gemini-3.5-flash-lite", "gemini-2.5-flash-lite").contains(chatModel)) {
            throw new IllegalStateException("Chat model is outside the reviewed Free Tier allowlist");
        }
        if (!"gemini-embedding-001".equals(embeddingModel)) {
            throw new IllegalStateException("Embedding model must match the reviewed Free Tier embedding contract");
        }
        if (embeddingDimensions != 768) throw new IllegalStateException("Embedding dimension must match the reviewed VECTOR(768) schema");
        if (turnsPerDay < 1 || turnsPerDay > 1000) throw new IllegalStateException("Daily question limit must be between 1 and 1000");
        if (retrievalTopK < 1 || retrievalTopK > 20) throw new IllegalStateException("Retrieval Top-K must be between 1 and 20");
        if (historyRetentionDays != 30) throw new IllegalStateException("History retention must follow the approved 30-day policy");
        if (requestTimeoutSeconds < 1 || requestTimeoutSeconds > 60) throw new IllegalStateException("AI timeout must be between 1 and 60 seconds");
        if (maxOutputTokens < 1 || maxOutputTokens > 1200) throw new IllegalStateException("AI output must be between 1 and 1200 tokens");
        if(embeddingCallsPerDay<1||documentCallsPerDay<1||documentCallsPerDay>embeddingCallsPerDay||chatCallsPerDay<1||providerCallsPerMinute<1)throw new IllegalStateException("Invalid Free Tier call limits");
    }

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public boolean isFreeTierConfirmed() { return freeTierConfirmed; }
    public void setFreeTierConfirmed(boolean value) { freeTierConfirmed = value; }
    public String getApiKey() { return apiKey; }
    public void setApiKey(String value) { apiKey = value; }
    public String getChatModel() { return chatModel; }
    public void setChatModel(String value) { chatModel = value; }
    public String getEmbeddingModel() { return embeddingModel; }
    public void setEmbeddingModel(String value) { embeddingModel = value; }
    public int getEmbeddingDimensions() { return embeddingDimensions; }
    public void setEmbeddingDimensions(int value) { embeddingDimensions = value; }
    public int getTurnsPerDay() { return turnsPerDay; }
    public void setTurnsPerDay(int value) { turnsPerDay = value; }
    public int getRetrievalTopK() { return retrievalTopK; }
    public void setRetrievalTopK(int value) { retrievalTopK = value; }
    public int getHistoryRetentionDays() { return historyRetentionDays; }
    public void setHistoryRetentionDays(int value) { historyRetentionDays = value; }
    public int getRequestTimeoutSeconds() { return requestTimeoutSeconds; }
    public void setRequestTimeoutSeconds(int value) { requestTimeoutSeconds = value; }
    public int getMaxOutputTokens() { return maxOutputTokens; }
    public void setMaxOutputTokens(int value) { maxOutputTokens = value; }
    public boolean isIndexerEnabled(){return indexerEnabled;}
    public void setIndexerEnabled(boolean value){indexerEnabled=value;}
    public int getEmbeddingCallsPerDay(){return embeddingCallsPerDay;}
    public void setEmbeddingCallsPerDay(int value){embeddingCallsPerDay=value;}
    public int getDocumentCallsPerDay(){return documentCallsPerDay;}
    public void setDocumentCallsPerDay(int value){documentCallsPerDay=value;}
    public int getChatCallsPerDay(){return chatCallsPerDay;}
    public void setChatCallsPerDay(int value){chatCallsPerDay=value;}
    public int getProviderCallsPerMinute(){return providerCallsPerMinute;}
    public void setProviderCallsPerMinute(int value){providerCallsPerMinute=value;}
}
