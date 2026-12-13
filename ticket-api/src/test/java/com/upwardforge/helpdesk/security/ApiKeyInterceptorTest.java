package com.upwardforge.helpdesk.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** Unit tests for the API key check, using Spring's fake request and response objects. */
class ApiKeyInterceptorTest {

    private static final String KEY = "test-key";

    /** Sends one request through the interceptor. Returns true if it would reach the controller. */
    private static boolean allows(ApiKeyInterceptor interceptor, String suppliedKey) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/tickets");
        if (suppliedKey != null) {
            request.addHeader(ApiKeyInterceptor.HEADER_NAME, suppliedKey);
        }
        return interceptor.preHandle(request, new MockHttpServletResponse(), new Object());
    }

    @Test
    void acceptsTheRightKey() {
        assertThat(allows(new ApiKeyInterceptor(KEY), KEY)).isTrue();
    }

    @Test
    void rejectsAMissingKey() {
        ApiKeyInterceptor interceptor = new ApiKeyInterceptor(KEY);

        assertThatThrownBy(() -> allows(interceptor, null))
                .isInstanceOf(InvalidApiKeyException.class)
                .hasMessageContaining("X-API-Key");
    }

    @Test
    void rejectsTheWrongKey() {
        ApiKeyInterceptor interceptor = new ApiKeyInterceptor(KEY);

        assertThatThrownBy(() -> allows(interceptor, "wrong-key")).isInstanceOf(InvalidApiKeyException.class);
        assertThatThrownBy(() -> allows(interceptor, "")).isInstanceOf(InvalidApiKeyException.class);
        assertThatThrownBy(() -> allows(interceptor, KEY + "x")).isInstanceOf(InvalidApiKeyException.class);
    }

    @Test
    void isSwitchedOffWhenNoKeyIsConfigured() {
        assertThat(allows(new ApiKeyInterceptor("  "), null)).isTrue();
    }
}
