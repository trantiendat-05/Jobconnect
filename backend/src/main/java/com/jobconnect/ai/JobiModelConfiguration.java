package com.jobconnect.ai;

import com.google.genai.Client;
import com.google.genai.types.HttpOptions;
import com.google.genai.types.HttpRetryOptions;
import io.micrometer.observation.ObservationRegistry;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.retry.support.RetryTemplate;

/** Infrastructure only. No startup calls, database access, retrieval or HTTP chat endpoint. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(JobiAiProperties.class)
@ConditionalOnProperty(prefix = "jobconnect.ai", name = "enabled", havingValue = "true")
public class JobiModelConfiguration {
    @Bean(destroyMethod = "close")
    @ConditionalOnMissingBean(name = "jobiGenAiClient")
    Client jobiGenAiClient(JobiAiProperties settings) {
        settings.validateForUse();
        return Client.builder().apiKey(settings.getApiKey().trim()).vertexAI(false)
                .httpOptions(HttpOptions.builder().timeout(settings.getRequestTimeoutSeconds() * 1000)
                        .retryOptions(HttpRetryOptions.builder().attempts(1).build()).build())
                .build();
    }

    @Bean
    GoogleGenAiChatModel jobiChatModel(@Qualifier("jobiGenAiClient") Client client, JobiAiProperties settings) {
        settings.validateForUse();
        return GoogleGenAiChatModel.builder().genAiClient(client)
                .defaultOptions(GoogleGenAiChatOptions.builder().model(settings.getChatModel())
                        .candidateCount(1).maxOutputTokens(settings.getMaxOutputTokens())
                        .googleSearchRetrieval(false).internalToolExecutionEnabled(false)
                        .includeThoughts(false).useCachedContent(false).build())
                .retryTemplate(RetryTemplate.builder().maxAttempts(1).build())
                .observationRegistry(ObservationRegistry.NOOP).build();
    }

    @Bean
    JobiGeminiEmbeddingModel jobiEmbeddingModel(@Qualifier("jobiGenAiClient") Client client,
                                               JobiAiProperties settings) {
        return new JobiGeminiEmbeddingModel(client, settings);
    }

    @Bean
    ChatClient jobiChatClient(GoogleGenAiChatModel jobiChatModel) {
        return ChatClient.builder(jobiChatModel)
                .defaultSystem("Bạn là Jobi, trợ lý tìm việc của JobConnect. Ưu tiên trả lời bằng tiếng Việt. "
                        + "Chỉ nêu thông tin tuyển dụng từ nguồn đã được hệ thống cung cấp và xác minh; "
                        + "thiếu dữ liệu thì nói rõ hoặc hỏi lại. Không tự tạo việc làm, công ty hay mức lương.")
                .build();
    }
}
