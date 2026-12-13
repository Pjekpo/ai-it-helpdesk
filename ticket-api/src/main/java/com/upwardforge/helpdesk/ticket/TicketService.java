package com.upwardforge.helpdesk.ticket;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.upwardforge.helpdesk.ticket.dto.AssignRequest;
import com.upwardforge.helpdesk.ticket.dto.CreateTicketRequest;
import com.upwardforge.helpdesk.ticket.dto.PagedResponse;
import com.upwardforge.helpdesk.ticket.dto.ResolveRequest;
import com.upwardforge.helpdesk.ticket.dto.TicketResponse;
import com.upwardforge.helpdesk.ticket.dto.TriageRequest;

/**
 * Loads a ticket, applies one action to it and saves the result.
 * The rules for each action are in {@link Ticket}.
 */
@Service
@Transactional
public class TicketService {

    /** Newest tickets first. The id breaks ties so paging is stable. */
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "createdAt", "id");

    private final TicketRepository tickets;
    private final Clock clock;

    public TicketService(TicketRepository tickets, Clock clock) {
        this.tickets = tickets;
        this.clock = clock;
    }

    public TicketResponse create(CreateTicketRequest request) {
        Instant now = now();
        TicketPriority priority = request.priority() != null ? request.priority() : TicketPriority.MEDIUM;
        Ticket ticket = Ticket.open(request.title().strip(), request.description().strip(),
                request.requesterName().strip(), request.requesterEmail().strip(), priority, now);
        return TicketResponse.from(tickets.save(ticket), now);
    }

    @Transactional(readOnly = true)
    public TicketResponse get(long id) {
        return TicketResponse.from(find(id), now());
    }

    @Transactional(readOnly = true)
    public PagedResponse<TicketResponse> search(TicketStatus status, TicketPriority priority,
                                                TicketCategory category, String text, int page, int size) {
        Instant now = now();
        Pageable pageable = PageRequest.of(page, size, NEWEST_FIRST);
        Page<Ticket> found = tickets.findAll(
                TicketSpecifications.matching(status, priority, category, text), pageable);
        return PagedResponse.from(found.map(ticket -> TicketResponse.from(ticket, now)));
    }

    public TicketResponse triage(long id, TriageRequest request) {
        Instant now = now();
        Ticket ticket = find(id);
        ticket.triage(request.category(), request.priority(), request.suggestedFix(), now);
        return TicketResponse.from(tickets.save(ticket), now);
    }

    /** Saves a triage worked out by the AI. See the ai package for how the values are produced. */
    public TicketResponse applyAiTriage(long id, TicketCategory category, TicketPriority priority,
                                        String suggestedFix, List<String> kbArticleIds) {
        Instant now = now();
        Ticket ticket = find(id);
        ticket.triageWithAi(category, priority, suggestedFix, kbArticleIds, now);
        return TicketResponse.from(tickets.save(ticket), now);
    }

    public TicketResponse assign(long id, AssignRequest request) {
        Instant now = now();
        Ticket ticket = find(id);
        ticket.assignTo(request.assignee().strip(), now);
        return TicketResponse.from(tickets.save(ticket), now);
    }

    public TicketResponse escalate(long id) {
        Instant now = now();
        Ticket ticket = find(id);
        ticket.escalate(now);
        return TicketResponse.from(tickets.save(ticket), now);
    }

    public TicketResponse resolve(long id, ResolveRequest request) {
        Instant now = now();
        Ticket ticket = find(id);
        ticket.resolve(request.resolutionNotes().strip(), now);
        return TicketResponse.from(tickets.save(ticket), now);
    }

    private Ticket find(long id) {
        return tickets.findById(id).orElseThrow(() -> new TicketNotFoundException(id));
    }

    /** Milliseconds are enough for deadlines, and every database stores them without rounding. */
    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MILLIS);
    }
}
