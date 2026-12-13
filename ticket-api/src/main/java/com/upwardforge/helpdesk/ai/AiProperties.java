package com.upwardforge.helpdesk.ai;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The helpdesk.ai.* settings. Every value comes from an environment variable (see application.yml).
 * If any of them is blank, AI triage is switched off and the rest of the API works as normal.
 */
@ConfigurationProperties(prefix = "helpdesk.ai")
public record AiProperties(OpenAi openai, Search search) {

    public record OpenAi(String endpoint, String apiKey, String chatDeployment, String embeddingDeployment,
                         String reasoningEffort) {
    }

    public record Search(String endpoint, String apiKey, String index) {
    }

    public boolean isConfigured() {
        return openai != null && search != null
                && hasText(openai.endpoint()) && hasText(openai.apiKey())
                && hasText(openai.chatDeployment()) && hasText(openai.embeddingDeployment())
                && hasText(search.endpoint()) && hasText(search.apiKey()) && hasText(search.index());
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
