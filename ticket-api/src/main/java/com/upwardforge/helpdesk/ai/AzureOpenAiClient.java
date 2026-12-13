package com.upwardforge.helpdesk.ai;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import tools.jackson.databind.JsonNode;

/**
 * Calls Azure OpenAI over its REST API (the "v1" endpoints, which need no api-version):
 * embeddings for the knowledge base search, and chat completions for the triage.
 *
 * "model" in each request is the name of the deployment in Azure, not the name of the model family.
 */
public class AzureOpenAiClient implements TextEmbedder, StructuredChat {

    /** Room for the answer plus any reasoning tokens a reasoning model spends first. */
    private static final int MAX_COMPLETION_TOKENS = 2000;

    private final RestClient http;
    private final String chatDeployment;
    private final String embeddingDeployment;
    private final String reasoningEffort;

    public AzureOpenAiClient(RestClient.Builder builder, AiProperties.OpenAi settings) {
        this.http = builder
                .baseUrl(withoutTrailingSlash(settings.endpoint()) + "/openai/v1")
                .defaultHeader("api-key", settings.apiKey())
                .build();
        this.chatDeployment = settings.chatDeployment();
        this.embeddingDeployment = settings.embeddingDeployment();
        this.reasoningEffort = settings.reasoningEffort();
    }

    @Override
    public List<Double> embed(String text) {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("model", embeddingDeployment);
        request.put("input", text);

        JsonNode vector = post("/embeddings", request).path("data").path(0).path("embedding");
        if (!vector.isArray() || vector.isEmpty()) {
            throw new AiServiceException("Azure OpenAI returned no embedding.");
        }
        List<Double> values = new ArrayList<>(vector.size());
        vector.forEach(number -> values.add(number.asDouble()));
        return values;
    }

    @Override
    public String complete(String systemPrompt, String userPrompt, String schemaName,
                           Map<String, Object> jsonSchema) {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("model", chatDeployment);
        request.put("messages", List.of(
                Map.of("role", "system", "content", systemPrompt),
                Map.of("role", "user", "content", userPrompt)));
        // Structured outputs: the model must answer with JSON that matches the schema exactly.
        request.put("response_format", Map.of(
                "type", "json_schema",
                "json_schema", Map.of("name", schemaName, "strict", true, "schema", jsonSchema)));
        request.put("max_completion_tokens", MAX_COMPLETION_TOKENS);
        if (reasoningEffort != null && !reasoningEffort.isBlank()) {
            // Only reasoning models accept this, so it is sent only when it has been configured.
            request.put("reasoning_effort", reasoningEffort);
        }

        JsonNode choice = post("/chat/completions", request).path("choices").path(0);
        JsonNode message = choice.path("message");
        if (message.hasNonNull("refusal")) {
            throw new AiServiceException("Azure OpenAI declined to answer this ticket.");
        }
        String content = message.path("content").asString("");
        if (content.isBlank()) {
            throw new AiServiceException("Azure OpenAI returned an empty answer (finish reason: "
                    + choice.path("finish_reason").asString("unknown") + ").");
        }
        return content;
    }

    private JsonNode post(String path, Map<String, Object> request) {
        try {
            JsonNode response = http.post().uri(path)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(JsonNode.class);
            if (response == null) {
                throw new AiServiceException("Azure OpenAI returned an empty response.");
            }
            return response;
        } catch (RestClientResponseException ex) {
            // The status code is safe to pass on. The response body is not, so it stays out of the message.
            throw new AiServiceException("Azure OpenAI returned HTTP " + ex.getStatusCode().value() + ".", ex);
        } catch (RestClientException ex) {
            throw new AiServiceException("Azure OpenAI could not be reached.", ex);
        }
    }

    static String withoutTrailingSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
