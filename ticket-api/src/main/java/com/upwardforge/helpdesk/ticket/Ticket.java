package com.upwardforge.helpdesk.ticket;

import java.time.Instant;
import java.util.List;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * An IT support ticket and the rules for moving it through its life:
 * raised, triaged, assigned, escalated, resolved.
 *
 * The rules live here, not in the service, so they can be unit tested without Spring or a database.
 */
@Entity
@Table(name = "tickets")
public class Ticket {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(nullable = false, length = 4000)
    private String description;

    @Column(nullable = false, length = 120)
    private String requesterName;

    @Column(nullable = false, length = 254)
    private String requesterEmail;

    /** Null until the ticket has been triaged. */
    @Enumerated(EnumType.STRING)
    @Column(length = 30)
    private TicketCategory category;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TicketPriority priority;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TicketStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private EscalationLevel escalationLevel;

    @Column(length = 120)
    private String assignedTo;

    /** Fix suggested at triage, taken from the knowledge base. */
    @Column(length = 4000)
    private String suggestedFix;

    /** Who triaged the ticket: a person or the AI. Null until it has been triaged. */
    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private TriageSource triageSource;

    /** Ids of the knowledge base articles the AI used, separated by commas. Null if there are none. */
    @Column(length = 500)
    private String kbArticles;

    @Column(length = 4000)
    private String resolutionNotes;

    @Column(nullable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    @Column(nullable = false)
    private Instant responseDueAt;

    @Column(nullable = false)
    private Instant resolutionDueAt;

    private Instant firstRespondedAt;

    private Instant resolvedAt;

    /** Required by JPA. Use {@link #open} to create a ticket. */
    protected Ticket() {
    }

    /** Raises a new ticket: open, at L1, with deadlines set from its priority. */
    public static Ticket open(String title, String description, String requesterName, String requesterEmail,
                              TicketPriority priority, Instant now) {
        Ticket ticket = new Ticket();
        ticket.title = title;
        ticket.description = description;
        ticket.requesterName = requesterName;
        ticket.requesterEmail = requesterEmail;
        ticket.status = TicketStatus.OPEN;
        ticket.escalationLevel = EscalationLevel.L1;
        ticket.createdAt = now;
        ticket.updatedAt = now;
        ticket.applyPriority(priority);
        return ticket;
    }

    /** Records a triage done by a person. Changing the priority moves the deadlines. */
    public void triage(TicketCategory category, TicketPriority priority, String suggestedFix, Instant now) {
        applyTriage(category, priority, suggestedFix, TriageSource.MANUAL, List.of(), now);
    }

    /** Records a triage done by the AI, with the knowledge base articles its fix came from. */
    public void triageWithAi(TicketCategory category, TicketPriority priority, String suggestedFix,
                             List<String> kbArticleIds, Instant now) {
        applyTriage(category, priority, suggestedFix, TriageSource.AI, kbArticleIds, now);
    }

    private void applyTriage(TicketCategory category, TicketPriority priority, String suggestedFix,
                             TriageSource source, List<String> kbArticleIds, Instant now) {
        requireNotResolved("triaged");
        this.category = category;
        this.suggestedFix = suggestedFix;
        this.triageSource = source;
        this.kbArticles = kbArticleIds.isEmpty() ? null : String.join(",", kbArticleIds);
        applyPriority(priority);
        this.updatedAt = now;
    }

    /** Hands the ticket to someone. The first assignment counts as the first response. */
    public void assignTo(String assignee, Instant now) {
        requireNotResolved("assigned");
        this.assignedTo = assignee;
        this.status = TicketStatus.IN_PROGRESS;
        markResponded(now);
        this.updatedAt = now;
    }

    /** Moves the ticket up one escalation level. */
    public void escalate(Instant now) {
        requireNotResolved("escalated");
        if (escalationLevel.isHighest()) {
            throw new InvalidTicketStateException(
                    "Ticket " + id + " is already at " + escalationLevel + ", the highest escalation level");
        }
        this.escalationLevel = escalationLevel.next();
        this.updatedAt = now;
    }

    /** Closes the ticket with a note saying what fixed it. */
    public void resolve(String resolutionNotes, Instant now) {
        requireNotResolved("resolved again");
        this.resolutionNotes = resolutionNotes;
        this.status = TicketStatus.RESOLVED;
        this.resolvedAt = now;
        markResponded(now);
        this.updatedAt = now;
    }

    /** True if the first response came after the deadline, or is still missing past the deadline. */
    public boolean isResponseBreached(Instant now) {
        Instant respondedOrNow = firstRespondedAt != null ? firstRespondedAt : now;
        return respondedOrNow.isAfter(responseDueAt);
    }

    /** True if the ticket was resolved after the deadline, or is still unresolved past the deadline. */
    public boolean isResolutionBreached(Instant now) {
        Instant resolvedOrNow = resolvedAt != null ? resolvedAt : now;
        return resolvedOrNow.isAfter(resolutionDueAt);
    }

    /** Deadlines always run from when the ticket was raised, whatever time the priority is set. */
    private void applyPriority(TicketPriority priority) {
        this.priority = priority;
        this.responseDueAt = createdAt.plus(priority.responseTarget());
        this.resolutionDueAt = createdAt.plus(priority.resolutionTarget());
    }

    private void markResponded(Instant now) {
        if (firstRespondedAt == null) {
            firstRespondedAt = now;
        }
    }

    private void requireNotResolved(String action) {
        if (status == TicketStatus.RESOLVED) {
            throw new InvalidTicketStateException("Ticket " + id + " is resolved and cannot be " + action);
        }
    }

    public Long getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public String getRequesterName() {
        return requesterName;
    }

    public String getRequesterEmail() {
        return requesterEmail;
    }

    public TicketCategory getCategory() {
        return category;
    }

    public TicketPriority getPriority() {
        return priority;
    }

    public TicketStatus getStatus() {
        return status;
    }

    public EscalationLevel getEscalationLevel() {
        return escalationLevel;
    }

    public String getAssignedTo() {
        return assignedTo;
    }

    public String getSuggestedFix() {
        return suggestedFix;
    }

    public TriageSource getTriageSource() {
        return triageSource;
    }

    /** The knowledge base article ids the AI used. Empty if there are none. */
    public List<String> getKbArticleIds() {
        return kbArticles == null ? List.of() : List.of(kbArticles.split(","));
    }

    public String getResolutionNotes() {
        return resolutionNotes;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Instant getResponseDueAt() {
        return responseDueAt;
    }

    public Instant getResolutionDueAt() {
        return resolutionDueAt;
    }

    public Instant getFirstRespondedAt() {
        return firstRespondedAt;
    }

    public Instant getResolvedAt() {
        return resolvedAt;
    }
}
