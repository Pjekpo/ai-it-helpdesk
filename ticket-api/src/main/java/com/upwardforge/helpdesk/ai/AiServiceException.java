package com.upwardforge.helpdesk.ai;

/** Thrown when Azure OpenAI or Azure AI Search fails or gives an unusable answer. Returned as HTTP 502. */
public class AiServiceException extends RuntimeException {

    public AiServiceException(String message) {
        super(message);
    }

    public AiServiceException(String message, Throwable cause) {
        super(message, cause);
    }
}
