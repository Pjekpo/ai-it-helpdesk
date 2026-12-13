package com.upwardforge.helpdesk.ticket;

import java.time.Duration;

/**
 * How urgent a ticket is. Each priority carries its service targets:
 * how quickly someone must first respond, and how quickly the ticket must be resolved.
 * Targets are measured in clock hours from the moment the ticket is raised.
 */
public enum TicketPriority {

    LOW(Duration.ofHours(8), Duration.ofHours(72)),
    MEDIUM(Duration.ofHours(4), Duration.ofHours(24)),
    HIGH(Duration.ofHours(1), Duration.ofHours(8)),
    URGENT(Duration.ofMinutes(15), Duration.ofHours(4));

    private final Duration responseTarget;
    private final Duration resolutionTarget;

    TicketPriority(Duration responseTarget, Duration resolutionTarget) {
        this.responseTarget = responseTarget;
        this.resolutionTarget = resolutionTarget;
    }

    public Duration responseTarget() {
        return responseTarget;
    }

    public Duration resolutionTarget() {
        return resolutionTarget;
    }
}
