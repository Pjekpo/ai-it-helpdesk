package com.upwardforge.helpdesk.ai;

import java.util.List;

import com.upwardforge.helpdesk.ticket.TicketCategory;
import com.upwardforge.helpdesk.ticket.TicketPriority;

/** What the AI proposes for a ticket, and which knowledge base articles it used. */
public record TriageSuggestion(TicketCategory category, TicketPriority priority, String suggestedFix,
                               List<String> articleIds) {
}
