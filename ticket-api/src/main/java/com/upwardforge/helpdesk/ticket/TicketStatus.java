package com.upwardforge.helpdesk.ticket;

public enum TicketStatus {
    /** Raised, nobody has picked it up yet. */
    OPEN,
    /** Assigned to someone who is working on it. */
    IN_PROGRESS,
    /** Fixed. A resolved ticket can no longer be changed. */
    RESOLVED
}
