package com.upwardforge.helpdesk.ticket.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import com.upwardforge.helpdesk.ticket.TicketCategory;
import com.upwardforge.helpdesk.ticket.TicketPriority;

/** The triage result: what the ticket is about, how urgent it is, and an optional suggested fix. */
public record TriageRequest(
        @NotNull TicketCategory category,
        @NotNull TicketPriority priority,
        @Size(max = 4000) String suggestedFix) {
}
