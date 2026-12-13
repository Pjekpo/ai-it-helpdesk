package com.upwardforge.helpdesk.ai;

import java.util.List;

import org.springframework.stereotype.Service;

import com.upwardforge.helpdesk.ticket.InvalidTicketStateException;
import com.upwardforge.helpdesk.ticket.TicketService;
import com.upwardforge.helpdesk.ticket.TicketStatus;
import com.upwardforge.helpdesk.ticket.dto.TicketResponse;

/**
 * AI triage for one ticket: find matching knowledge base articles, ask the model for a category,
 * priority and fix, then save the result on the ticket.
 *
 * This class is not transactional on purpose. The AI calls take seconds, and no database
 * connection should be held open while waiting for them. The ticket is read in one short
 * transaction and updated in another, both inside {@link TicketService}.
 */
@Service
public class TriageService {

    /** How many knowledge base articles the model is shown for each ticket. */
    static final int ARTICLES_PER_TICKET = 3;

    private final TicketService tickets;
    private final KnowledgeBase knowledgeBase;
    private final TriageModel model;

    public TriageService(TicketService tickets, KnowledgeBase knowledgeBase, TriageModel model) {
        this.tickets = tickets;
        this.knowledgeBase = knowledgeBase;
        this.model = model;
    }

    public TicketResponse autoTriage(long ticketId) {
        TicketResponse ticket = tickets.get(ticketId);
        if (ticket.status() == TicketStatus.RESOLVED) {
            // Checked before the AI calls, so a resolved ticket costs nothing.
            throw new InvalidTicketStateException("Ticket " + ticketId + " is resolved and cannot be triaged");
        }

        List<KbArticle> articles = knowledgeBase.search(
                ticket.title() + "\n" + ticket.description(), ARTICLES_PER_TICKET);
        TriageSuggestion suggestion = model.suggest(ticket.title(), ticket.description(), articles);

        // Keep only article ids that were really shown to the model, in case it invents one.
        List<String> shownIds = articles.stream().map(KbArticle::id).toList();
        List<String> usedIds = suggestion.articleIds().stream().filter(shownIds::contains).distinct().toList();

        return tickets.applyAiTriage(ticketId, suggestion.category(), suggestion.priority(),
                suggestion.suggestedFix(), usedIds);
    }

    public List<KbArticle> searchKnowledgeBase(String text, int limit) {
        return knowledgeBase.search(text, limit);
    }
}
