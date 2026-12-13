package com.upwardforge.helpdesk.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/**
 * Checks the exact HTTP requests sent to Azure OpenAI and how its answers are read.
 * A mock server stands in for Azure, so no network or key is needed.
 */
class AzureOpenAiClientTest {

    private static final Map<String, Object> SCHEMA = Map.of("type", "object");

    private MockRestServiceServer azure;

    private AzureOpenAiClient client(String reasoningEffort) {
        RestClient.Builder builder = RestClient.builder();
        azure = MockRestServiceServer.bindTo(builder).build();
        // The trailing slash is how the Azure portal shows the endpoint. It must not end up doubled.
        return new AzureOpenAiClient(builder, new AiProperties.OpenAi("https://uf-ai.openai.azure.com/",
                "secret-key", "triage-chat", "kb-embed", reasoningEffort));
    }

    @Test
    void embeddingRequestUsesTheV1EndpointTheKeyHeaderAndTheDeploymentName() {
        AzureOpenAiClient client = client("");
        azure.expect(requestTo("https://uf-ai.openai.azure.com/openai/v1/embeddings"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("api-key", "secret-key"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.model").value("kb-embed"))
                .andExpect(jsonPath("$.input").value("printer offline"))
                .andRespond(withSuccess("""
                        {"object": "list", "data": [{"object": "embedding", "index": 0,
                         "embedding": [0.25, -0.5, 1]}], "model": "text-embedding-3-small"}""",
                        MediaType.APPLICATION_JSON));

        assertThat(client.embed("printer offline")).containsExactly(0.25, -0.5, 1.0);
        azure.verify();
    }

    @Test
    void chatRequestAsksForStrictJsonAndReturnsTheMessageContent() {
        AzureOpenAiClient client = client("");
        azure.expect(requestTo("https://uf-ai.openai.azure.com/openai/v1/chat/completions"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("api-key", "secret-key"))
                .andExpect(jsonPath("$.model").value("triage-chat"))
                .andExpect(jsonPath("$.messages.length()").value(2))
                .andExpect(jsonPath("$.messages[0].role").value("system"))
                .andExpect(jsonPath("$.messages[0].content").value("You are a helpdesk."))
                .andExpect(jsonPath("$.messages[1].role").value("user"))
                .andExpect(jsonPath("$.messages[1].content").value("Ticket title: Printer offline"))
                .andExpect(jsonPath("$.response_format.type").value("json_schema"))
                .andExpect(jsonPath("$.response_format.json_schema.name").value("ticket_triage"))
                .andExpect(jsonPath("$.response_format.json_schema.strict").value(true))
                .andExpect(jsonPath("$.response_format.json_schema.schema.type").value("object"))
                .andExpect(jsonPath("$.max_completion_tokens").value(2000))
                // Not sent unless configured: models that are not reasoning models reject it.
                .andExpect(jsonPath("$.reasoning_effort").doesNotExist())
                // Never sent: reasoning models reject a temperature.
                .andExpect(jsonPath("$.temperature").doesNotExist())
                .andRespond(withSuccess("""
                        {"choices": [{"index": 0, "finish_reason": "stop",
                          "message": {"role": "assistant", "content": "{\\"category\\": \\"PRINTING\\"}",
                                      "refusal": null}}]}""", MediaType.APPLICATION_JSON));

        String answer = client.complete("You are a helpdesk.", "Ticket title: Printer offline", "ticket_triage",
                SCHEMA);

        assertThat(answer).isEqualTo("{\"category\": \"PRINTING\"}");
        azure.verify();
    }

    @Test
    void reasoningEffortIsSentWhenConfigured() {
        AzureOpenAiClient client = client("low");
        azure.expect(requestTo("https://uf-ai.openai.azure.com/openai/v1/chat/completions"))
                .andExpect(jsonPath("$.reasoning_effort").value("low"))
                .andRespond(withSuccess("""
                        {"choices": [{"finish_reason": "stop", "message": {"content": "{}"}}]}""",
                        MediaType.APPLICATION_JSON));

        assertThat(client.complete("system", "user", "ticket_triage", SCHEMA)).isEqualTo("{}");
        azure.verify();
    }

    @Test
    void aRefusalIsReportedAsAnAiFailure() {
        AzureOpenAiClient client = client("");
        azure.expect(requestTo("https://uf-ai.openai.azure.com/openai/v1/chat/completions"))
                .andRespond(withSuccess("""
                        {"choices": [{"finish_reason": "stop",
                          "message": {"content": null, "refusal": "I cannot help with that."}}]}""",
                        MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.complete("system", "user", "ticket_triage", SCHEMA))
                .isInstanceOf(AiServiceException.class)
                .hasMessageContaining("declined");
    }

    @Test
    void anEmptyAnswerNamesTheFinishReason() {
        AzureOpenAiClient client = client("");
        azure.expect(requestTo("https://uf-ai.openai.azure.com/openai/v1/chat/completions"))
                .andRespond(withSuccess("""
                        {"choices": [{"finish_reason": "length", "message": {"content": ""}}]}""",
                        MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.complete("system", "user", "ticket_triage", SCHEMA))
                .isInstanceOf(AiServiceException.class)
                .hasMessageContaining("length");
    }

    @Test
    void anHttpErrorBecomesAnAiFailureThatNamesTheStatusButNeverTheKeyOrTheBody() {
        AzureOpenAiClient client = client("");
        azure.expect(requestTo("https://uf-ai.openai.azure.com/openai/v1/chat/completions"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).contentType(MediaType.APPLICATION_JSON)
                        .body("""
                                {"error": {"code": "429", "message": "Rate limit for internal-detail exceeded."}}"""));

        assertThatThrownBy(() -> client.complete("system", "user", "ticket_triage", SCHEMA))
                .isInstanceOf(AiServiceException.class)
                .hasMessage("Azure OpenAI returned HTTP 429.")
                .hasMessageNotContaining("secret-key")
                .hasMessageNotContaining("internal-detail");
    }

    @Test
    void anEmbeddingResponseWithNoVectorIsAnAiFailure() {
        AzureOpenAiClient client = client("");
        azure.expect(requestTo("https://uf-ai.openai.azure.com/openai/v1/embeddings"))
                .andRespond(withSuccess("{\"data\": []}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.embed("printer offline"))
                .isInstanceOf(AiServiceException.class)
                .hasMessageContaining("no embedding");
    }

    @Test
    void trailingSlashIsRemovedFromEndpoints() {
        assertThat(AzureOpenAiClient.withoutTrailingSlash("https://x.openai.azure.com/"))
                .isEqualTo("https://x.openai.azure.com");
        assertThat(AzureOpenAiClient.withoutTrailingSlash("https://x.openai.azure.com"))
                .isEqualTo("https://x.openai.azure.com");
        assertThat(List.of(AzureOpenAiClient.withoutTrailingSlash(""))).containsExactly("");
    }
}
