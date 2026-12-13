package com.upwardforge.helpdesk.ai;

import java.time.Duration;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.BufferingClientHttpRequestFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Wires up the AI triage. With the Azure settings present it talks to Azure OpenAI and Azure AI Search.
 * Without them it creates stand-ins that answer "not configured", so the rest of the API runs as normal.
 */
@Configuration
@EnableConfigurationProperties(AiProperties.class)
public class AiConfig {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    /** Reasoning models can take a while, and the free search tier is slow on its first call. */
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(60);

    @Bean
    KnowledgeBase knowledgeBase(AiProperties settings, RestClient.Builder builder) {
        if (!settings.isConfigured()) {
            return (text, limit) -> {
                throw new AiNotConfiguredException();
            };
        }
        AzureOpenAiClient openAi = new AzureOpenAiClient(withTimeouts(builder), settings.openai());
        return new AzureAiSearchKnowledgeBase(withTimeouts(builder), settings.search(), openAi);
    }

    @Bean
    TriageModel triageModel(AiProperties settings, RestClient.Builder builder) {
        if (!settings.isConfigured()) {
            return (title, description, articles) -> {
                throw new AiNotConfiguredException();
            };
        }
        return new AzureOpenAiTriageModel(new AzureOpenAiClient(withTimeouts(builder), settings.openai()));
    }

    private static RestClient.Builder withTimeouts(RestClient.Builder builder) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(CONNECT_TIMEOUT);
        factory.setReadTimeout(READ_TIMEOUT);
        // Buffering sends each request with a Content-Length header instead of in chunks,
        // which every gateway in front of an API accepts.
        return builder.clone().requestFactory(new BufferingClientHttpRequestFactory(factory));
    }
}
