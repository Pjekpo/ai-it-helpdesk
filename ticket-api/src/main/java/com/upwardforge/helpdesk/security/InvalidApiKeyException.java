package com.upwardforge.helpdesk.security;

/** Thrown when an API call has no key or the wrong key. Returned as HTTP 401. */
public class InvalidApiKeyException extends RuntimeException {

    public InvalidApiKeyException() {
        super("Send a valid API key in the " + ApiKeyInterceptor.HEADER_NAME + " header.");
    }
}
