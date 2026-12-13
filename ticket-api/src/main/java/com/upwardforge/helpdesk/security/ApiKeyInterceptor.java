package com.upwardforge.helpdesk.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Checks the shared key sent in the X-API-Key header. {@link WebConfig} applies it to /api/**.
 *
 * The key comes from the helpdesk.api-key property. It is blank for local runs, which switches
 * the check off. The "azure" profile reads it from the HELPDESK_API_KEY environment variable
 * and the app refuses to start without it, so the deployed API is never left open.
 *
 * This is an interceptor, not a servlet filter, on purpose. Spring decides which requests are
 * /api/** with the same matching it uses to pick the controller, so an oddly written URL
 * (encoded characters, extra slashes, "..") cannot reach a controller without passing this check.
 */
@Component
public class ApiKeyInterceptor implements HandlerInterceptor {

    public static final String HEADER_NAME = "X-API-Key";

    private final byte[] expectedKey;

    public ApiKeyInterceptor(@Value("${helpdesk.api-key:}") String apiKey) {
        this.expectedKey = apiKey.strip().getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        boolean checkDisabled = expectedKey.length == 0;
        if (checkDisabled) {
            return true;
        }
        String suppliedKey = request.getHeader(HEADER_NAME);
        if (suppliedKey == null || !matches(suppliedKey)) {
            throw new InvalidApiKeyException();
        }
        return true;
    }

    /** MessageDigest.isEqual takes the same time whether the keys differ early or late. */
    private boolean matches(String suppliedKey) {
        return MessageDigest.isEqual(expectedKey, suppliedKey.getBytes(StandardCharsets.UTF_8));
    }
}
