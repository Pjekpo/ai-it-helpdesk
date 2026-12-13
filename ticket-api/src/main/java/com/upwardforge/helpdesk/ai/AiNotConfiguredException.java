package com.upwardforge.helpdesk.ai;

/** Thrown when AI triage is used but the Azure settings are missing. Returned as HTTP 503. */
public class AiNotConfiguredException extends RuntimeException {

    public AiNotConfiguredException() {
        super("AI triage is not configured on this server.");
    }
}
