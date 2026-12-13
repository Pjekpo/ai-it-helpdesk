package com.upwardforge.helpdesk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import com.jayway.jsonpath.JsonPath;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Starts the whole application with AI triage switched on and pointed at a small local web server
 * that answers like Azure OpenAI and Azure AI Search. The real HTTP clients, the real settings and
 * the real database code all run. Only Azure itself is replaced.
 */
@SpringBootTest
@AutoConfigureMockMvc
class AiTriageIntegrationTest {

    private static final String SEARCH_PATH = "/indexes/helpdesk-kb/docs/search";
    private static final String EMBEDDINGS_PATH = "/openai/v1/embeddings";
    private static final String CHAT_PATH = "/openai/v1/chat/completions";

    private static final String SEARCH_ANSWER = """
            {"value": [
              {"@search.score": 0.033, "id": "mfa-new-phone", "title": "Set up MFA again after changing phone",
               "category": "ACCOUNT_ACCESS", "content": "An admin requires the user to re-register MFA."},
              {"@search.score": 0.016, "id": "password-reset", "title": "Reset a forgotten password",
               "category": "ACCOUNT_ACCESS", "content": "An admin resets the password in the admin centre."}]}""";

    /** The chat answer is a JSON document whose "content" is itself a JSON string, as Azure OpenAI returns it. */
    private static final String CHAT_ANSWER = """
            {"choices": [{"index": 0, "finish_reason": "stop", "message": {"role": "assistant", "refusal": null,
              "content": "{\\"category\\": \\"ACCOUNT_ACCESS\\", \\"priority\\": \\"HIGH\\", \\"suggestedFix\\": \
            \\"1. Ask an admin to require MFA re-registration.\\\\n2. Sign in and set up the Authenticator app again.\\", \
            \\"articleIds\\": [\\"mfa-new-phone\\", \\"not-a-real-article\\"]}"}}]}""";

    private static final Map<String, String> answers = new ConcurrentHashMap<>();
    private static final Map<String, Integer> statuses = new ConcurrentHashMap<>();
    private static final List<String> calls = new CopyOnWriteArrayList<>();
    private static final Map<String, String> lastBody = new ConcurrentHashMap<>();
    private static final Map<String, String> lastKey = new ConcurrentHashMap<>();
    private static final Map<String, String> lastContentLength = new ConcurrentHashMap<>();
    private static final Map<String, String> lastTransferEncoding = new ConcurrentHashMap<>();
    private static HttpServer fakeAzure;

    @Autowired
    private MockMvc mockMvc;

    @DynamicPropertySource
    static void pointTheAiSettingsAtTheFakeAzure(DynamicPropertyRegistry registry) throws IOException {
        fakeAzure = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        fakeAzure.createContext("/", AiTriageIntegrationTest::answer);
        fakeAzure.start();
        String url = "http://localhost:" + fakeAzure.getAddress().getPort();

        registry.add("helpdesk.ai.openai.endpoint", () -> url + "/");
        registry.add("helpdesk.ai.openai.api-key", () -> "test-openai-key");
        registry.add("helpdesk.ai.openai.chat-deployment", () -> "triage-chat");
        registry.add("helpdesk.ai.openai.embedding-deployment", () -> "kb-embed");
        registry.add("helpdesk.ai.openai.reasoning-effort", () -> "low");
        registry.add("helpdesk.ai.search.endpoint", () -> url);
        registry.add("helpdesk.ai.search.api-key", () -> "test-search-key");
        registry.add("helpdesk.ai.search.index", () -> "helpdesk-kb");
    }

    @AfterAll
    static void stopTheFakeAzure() {
        fakeAzure.stop(0);
    }

    private static void answer(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        calls.add(exchange.getRequestMethod() + " " + path);
        lastBody.put(path, new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
        lastKey.put(path, String.valueOf(exchange.getRequestHeaders().getFirst("api-key")));
        lastContentLength.put(path, String.valueOf(exchange.getRequestHeaders().getFirst("Content-Length")));
        lastTransferEncoding.put(path, String.valueOf(exchange.getRequestHeaders().getFirst("Transfer-Encoding")));

        int status = statuses.getOrDefault(path, 200);
        byte[] body = (status == 200 ? answers.getOrDefault(path, "{}") : "{\"error\": {\"message\": \"stub failure\"}}")
                .getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }

    @BeforeEach
    void resetTheFakeAzure() {
        answers.clear();
        answers.put(EMBEDDINGS_PATH, "{\"data\": [{\"index\": 0, \"embedding\": [0.1, 0.2, 0.3]}]}");
        answers.put(SEARCH_PATH, SEARCH_ANSWER);
        answers.put(CHAT_PATH, CHAT_ANSWER);
        statuses.clear();
        calls.clear();
        lastBody.clear();
        lastKey.clear();
        lastContentLength.clear();
        lastTransferEncoding.clear();
    }

    private int raiseTicket() throws Exception {
        String created = mockMvc.perform(post("/api/tickets").contentType(MediaType.APPLICATION_JSON).content("""
                        {
                          "title": "MFA code never arrives",
                          "description": "I changed my phone and the Authenticator app no longer shows my account.",
                          "requesterName": "Amara Lewis",
                          "requesterEmail": "amara@example.com"
                        }"""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.triageSource").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(created, "$.id");
    }

    @Test
    void aTicketIsTriagedFromTheKnowledgeBaseAndTheResultIsSaved() throws Exception {
        int id = raiseTicket();

        mockMvc.perform(post("/api/tickets/" + id + "/auto-triage"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.category").value("ACCOUNT_ACCESS"))
                .andExpect(jsonPath("$.priority").value("HIGH"))
                .andExpect(jsonPath("$.triageSource").value("AI"))
                .andExpect(jsonPath("$.suggestedFix").value(
                        "1. Ask an admin to require MFA re-registration.\n2. Sign in and set up the Authenticator app again."))
                // The model also named an article it was never shown. Only the real one is kept.
                .andExpect(jsonPath("$.kbArticles.length()").value(1))
                .andExpect(jsonPath("$.kbArticles[0]").value("mfa-new-phone"));

        // Azure was called in order: embed the ticket, search the knowledge base, ask the chat model.
        assertThat(calls).containsExactly("POST " + EMBEDDINGS_PATH, "POST " + SEARCH_PATH, "POST " + CHAT_PATH);
        assertThat(lastKey).containsEntry(EMBEDDINGS_PATH, "test-openai-key")
                .containsEntry(CHAT_PATH, "test-openai-key")
                .containsEntry(SEARCH_PATH, "test-search-key");

        // Every request states its length up front and none is sent in chunks.
        for (String path : List.of(EMBEDDINGS_PATH, SEARCH_PATH, CHAT_PATH)) {
            assertThat(Integer.parseInt(lastContentLength.get(path)))
                    .isEqualTo(lastBody.get(path).getBytes(StandardCharsets.UTF_8).length);
            assertThat(lastTransferEncoding.get(path)).isEqualTo("null");
        }

        String embeddingRequest = lastBody.get(EMBEDDINGS_PATH);
        assertThat((String) JsonPath.read(embeddingRequest, "$.model")).isEqualTo("kb-embed");
        assertThat((String) JsonPath.read(embeddingRequest, "$.input")).startsWith("MFA code never arrives\nI changed");

        String searchRequest = lastBody.get(SEARCH_PATH);
        assertThat((String) JsonPath.read(searchRequest, "$.search")).startsWith("MFA code never arrives I changed");
        assertThat((Integer) JsonPath.read(searchRequest, "$.vectorQueries[0].vector.length()")).isEqualTo(3);
        assertThat((Integer) JsonPath.read(searchRequest, "$.top")).isEqualTo(3);

        String chatRequest = lastBody.get(CHAT_PATH);
        assertThat((String) JsonPath.read(chatRequest, "$.model")).isEqualTo("triage-chat");
        assertThat((String) JsonPath.read(chatRequest, "$.reasoning_effort")).isEqualTo("low");
        assertThat((Boolean) JsonPath.read(chatRequest, "$.response_format.json_schema.strict")).isTrue();
        assertThat((String) JsonPath.read(chatRequest, "$.messages[1].content"))
                .contains("Ticket title: MFA code never arrives")
                .contains("[mfa-new-phone] Set up MFA again after changing phone")
                .contains("[password-reset] Reset a forgotten password");

        // Saved in the database: a fresh read shows the AI triage, and HIGH moved the response deadline to 1 hour.
        String saved = mockMvc.perform(get("/api/tickets/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.triageSource").value("AI"))
                .andExpect(jsonPath("$.kbArticles[0]").value("mfa-new-phone"))
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andReturn().getResponse().getContentAsString();
        Instant createdAt = Instant.parse(JsonPath.read(saved, "$.createdAt"));
        Instant responseDueAt = Instant.parse(JsonPath.read(saved, "$.responseDueAt"));
        assertThat(Duration.between(createdAt, responseDueAt)).isEqualTo(Duration.ofHours(1));
    }

    @Test
    void whenTheChatModelFailsTheApiAnswers502AndTheTicketIsLeftUntouched() throws Exception {
        int id = raiseTicket();
        statuses.put(CHAT_PATH, 500);

        mockMvc.perform(post("/api/tickets/" + id + "/auto-triage"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.detail").value("Azure OpenAI returned HTTP 500."));

        mockMvc.perform(get("/api/tickets/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.category").doesNotExist())
                .andExpect(jsonPath("$.triageSource").doesNotExist())
                .andExpect(jsonPath("$.priority").value("MEDIUM"));
    }

    @Test
    void whenTheSearchFailsTheChatModelIsNeverCalled() throws Exception {
        int id = raiseTicket();
        statuses.put(SEARCH_PATH, 403);

        mockMvc.perform(post("/api/tickets/" + id + "/auto-triage"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.detail").value("Azure AI Search returned HTTP 403."));

        assertThat(calls).doesNotContain("POST " + CHAT_PATH);
    }

    @Test
    void aModelAnswerOutsideTheAllowedValuesIsRejectedAndNothingIsSaved() throws Exception {
        int id = raiseTicket();
        answers.put(CHAT_PATH, """
                {"choices": [{"finish_reason": "stop", "message": {"content":
                  "{\\"category\\": \\"COFFEE\\", \\"priority\\": \\"HIGH\\", \\"suggestedFix\\": \\"x\\", \\"articleIds\\": []}"}}]}""");

        mockMvc.perform(post("/api/tickets/" + id + "/auto-triage"))
                .andExpect(status().isBadGateway());

        mockMvc.perform(get("/api/tickets/" + id))
                .andExpect(jsonPath("$.triageSource").doesNotExist());
    }

    @Test
    void aResolvedTicketIsRejectedWithoutCallingAzure() throws Exception {
        int id = raiseTicket();
        mockMvc.perform(post("/api/tickets/" + id + "/resolve").contentType(MediaType.APPLICATION_JSON).content("""
                        {"resolutionNotes": "User re-registered MFA."}"""))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/tickets/" + id + "/auto-triage"))
                .andExpect(status().isConflict());

        assertThat(calls).isEmpty();
    }

    @Test
    void theKnowledgeBaseCanBeSearchedOverHttp() throws Exception {
        mockMvc.perform(get("/api/kb/search").param("q", "new phone authenticator").param("limit", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value("mfa-new-phone"))
                .andExpect(jsonPath("$[1].id").value("password-reset"));

        assertThat((Integer) JsonPath.read(lastBody.get(SEARCH_PATH), "$.top")).isEqualTo(2);
        assertThat(calls).containsExactly("POST " + EMBEDDINGS_PATH, "POST " + SEARCH_PATH);
    }

    @Test
    void theOpenApiFileListsTheAiOperations() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/tickets/{id}/auto-triage'].post.operationId")
                        .value("autoTriageTicket"))
                .andExpect(jsonPath("$.paths['/api/kb/search'].get.operationId").value("searchKnowledgeBase"));
    }
}
