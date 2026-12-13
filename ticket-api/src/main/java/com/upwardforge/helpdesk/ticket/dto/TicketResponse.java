package com.upwardforge.helpdesk.ticket.dto;

import java.time.Instant;
import java.util.List;

import com.upwardforge.helpdesk.ticket.EscalationLevel;
import com.upwardforge.helpdesk.ticket.Ticket;
import com.upwardforge.helpdesk.ticket.TicketCategory;
import com.upwardforge.helpdesk.ticket.TicketPriority;
import com.upwardforge.helpdesk.ticket.TicketStatus;
import com.upwardforge.helpdesk.ticket.TriageSource;

/** The ticket as the API returns it, including whether either deadline has been missed. */
public record TicketResponse(
        Long id,
        String title,
        String description,
        String requesterName,
        String requesterEmail,
        TicketCategory category,
        TicketPriority priority,
        TicketStatus status,
        EscalationLevel escalationLevel,
        String assignedTo,
        String suggestedFix,
        TriageSource triageSource,
        List<String> kbArticles,
        String resolutionNotes,
        Instant createdAt,
        Instant updatedAt,
        Instant responseDueAt,
        Instant resolutionDueAt,
        Instant firstRespondedAt,
        Instant resolvedAt,
        boolean responseBreached,
        boolean resolutionBreached) {

    public static TicketResponse from(Ticket ticket, Instant now) {
        return new TicketResponse(
                ticket.getId(),
                ticket.getTitle(),
                ticket.getDescription(),
                ticket.getRequesterName(),
                ticket.getRequesterEmail(),
                ticket.getCategory(),
                ticket.getPriority(),
                ticket.getStatus(),
                ticket.getEscalationLevel(),
                ticket.getAssignedTo(),
                ticket.getSuggestedFix(),
                ticket.getTriageSource(),
                ticket.getKbArticleIds(),
                ticket.getResolutionNotes(),
                ticket.getCreatedAt(),
                ticket.getUpdatedAt(),
                ticket.getResponseDueAt(),
                ticket.getResolutionDueAt(),
                ticket.getFirstRespondedAt(),
                ticket.getResolvedAt(),
                ticket.isResponseBreached(now),
                ticket.isResolutionBreached(now));
    }
}
