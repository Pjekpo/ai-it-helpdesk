package com.upwardforge.helpdesk;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import com.upwardforge.helpdesk.security.ApiKeyInterceptor;

/**
 * Starts the application on a real port with an API key configured, the way it runs on Azure,
 * and calls it over HTTP. A real server is used so that URLs are handled exactly as in production.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "helpdesk.api-key=integration-test-key")
class ApiKeyIntegrationTest {

    private static final String KEY = "integration-test-key";

    private final HttpClient http = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).build();

    @LocalServerPort
    private int port;

    /** The path is sent exactly as written: no decoding, no tidying up. */
    private HttpResponse<String> get(String path, String key) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET();
        if (key != null) {
            request.header(ApiKeyInterceptor.HEADER_NAME, key);
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void apiCallsWithoutTheKeyAreRejected() throws Exception {
        HttpResponse<String> response = get("/api/tickets", null);

        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.headers().firstValue("Content-Type")).hasValue("application/problem+json");
        assertThat(response.body()).contains("X-API-Key");
    }

    @Test
    void apiCallsWithTheWrongKeyAreRejected() throws Exception {
        assertThat(get("/api/tickets", "wrong-key").statusCode()).isEqualTo(401);
    }

    @Test
    void apiCallsWithTheKeyAreAllowed() throws Exception {
        assertThat(get("/api/tickets", KEY).statusCode()).isEqualTo(200);
        assertThat(get("/api/sla-targets", KEY).statusCode()).isEqualTo(200);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/actuator/health", "/v3/api-docs", "/swagger-ui/index.html"})
    void theHealthCheckAndTheApiDocsNeedNoKey(String path) throws Exception {
        assertThat(get(path, null).statusCode()).isEqualTo(200);
    }

    /**
     * Each of these is another way of writing a path under /api. Some of them do reach a controller
     * when the key is sent, so none may ever succeed without it.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "/api/sla-targets",
            "/%61pi/tickets",
            "/api/%74ickets",
            "/api;v=1/tickets",
            "/api/tickets;x=1",
            "/api/tickets/",
            "//api/tickets",
            "/x/../api/tickets",
            "/api/../api/tickets",
            "/swagger-ui/../api/tickets",
            "/API/tickets"
    })
    void noWayOfWritingAnApiUrlGetsPastTheKeyCheck(String path) throws Exception {
        assertThat(get(path, null).statusCode()).isIn(400, 401, 404);
    }
}
