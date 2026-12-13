package com.upwardforge.helpdesk.ticket;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/**
 * Database tests. Flyway builds the schema from the real migration script, then Hibernate checks
 * the Ticket entity against it, so a mismatch between the two fails here.
 *
 * Replace.NONE keeps the datasource from application.yml (H2 in SQL Server mode).
 * Each test runs in a transaction that is rolled back afterwards.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class TicketRepositoryTest {

    private static final Instant RAISED_AT = Instant.parse("2026-12-01T09:00:00Z");
    private static final Pageable NEWEST_FIRST =
            PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "createdAt", "id"));

    @Autowired
    private TicketRepository tickets;

    @Autowired
    private TestEntityManager entityManager;

    @BeforeEach
    void startWithAnEmptyTable() {
        tickets.deleteAllInBatch();
    }

    private Ticket save(String title, String description, TicketPriority priority, Instant raisedAt) {
        return tickets.save(Ticket.open(title, description, "Sam Carter", "sam@example.com", priority, raisedAt));
    }

    private List<String> titlesMatching(TicketStatus status, TicketPriority priority, TicketCategory category,
                                        String text) {
        entityManager.flush();
        return tickets.findAll(TicketSpecifications.matching(status, priority, category, text), NEWEST_FIRST)
                .map(Ticket::getTitle).getContent();
    }

    @Test
    void savesATicketAndReadsItBackUnchanged() {
        Ticket ticket = save("Printer offline", "The office printer shows as offline.", TicketPriority.HIGH, RAISED_AT);
        ticket.triage(TicketCategory.PRINTING, TicketPriority.HIGH, "Restart the print spooler.",
                RAISED_AT.plus(Duration.ofMinutes(2)));
        ticket.assignTo("Praise", RAISED_AT.plus(Duration.ofMinutes(5)));
        entityManager.flush();
        entityManager.clear();

        Ticket reloaded = tickets.findById(ticket.getId()).orElseThrow();

        assertThat(reloaded.getId()).isNotNull();
        assertThat(reloaded.getTitle()).isEqualTo("Printer offline");
        assertThat(reloaded.getCategory()).isEqualTo(TicketCategory.PRINTING);
        assertThat(reloaded.getPriority()).isEqualTo(TicketPriority.HIGH);
        assertThat(reloaded.getStatus()).isEqualTo(TicketStatus.IN_PROGRESS);
        assertThat(reloaded.getEscalationLevel()).isEqualTo(EscalationLevel.L1);
        assertThat(reloaded.getAssignedTo()).isEqualTo("Praise");
        assertThat(reloaded.getSuggestedFix()).isEqualTo("Restart the print spooler.");
        assertThat(reloaded.getCreatedAt()).isEqualTo(RAISED_AT);
        assertThat(reloaded.getResponseDueAt()).isEqualTo(RAISED_AT.plus(Duration.ofHours(1)));
        assertThat(reloaded.getFirstRespondedAt()).isEqualTo(RAISED_AT.plus(Duration.ofMinutes(5)));
        assertThat(reloaded.getResolvedAt()).isNull();
    }

    @Test
    void searchWithNoFiltersReturnsEverythingNewestFirst() {
        save("Oldest", "First ticket.", TicketPriority.LOW, RAISED_AT);
        save("Newest", "Third ticket.", TicketPriority.LOW, RAISED_AT.plus(Duration.ofHours(2)));
        save("Middle", "Second ticket.", TicketPriority.LOW, RAISED_AT.plus(Duration.ofHours(1)));

        assertThat(titlesMatching(null, null, null, null)).containsExactly("Newest", "Middle", "Oldest");
    }

    @Test
    void searchFiltersByStatusPriorityAndCategory() {
        Ticket vpn = save("VPN keeps dropping", "Disconnects every few minutes.", TicketPriority.MEDIUM, RAISED_AT);
        vpn.triage(TicketCategory.NETWORK_VPN, TicketPriority.HIGH, null, RAISED_AT);
        Ticket printer = save("Printer offline", "Shows as offline.", TicketPriority.LOW, RAISED_AT);
        printer.triage(TicketCategory.PRINTING, TicketPriority.LOW, null, RAISED_AT);
        printer.resolve("Restarted the print spooler.", RAISED_AT.plus(Duration.ofMinutes(30)));
        save("New laptop request", "Not triaged yet.", TicketPriority.MEDIUM, RAISED_AT);

        assertThat(titlesMatching(TicketStatus.RESOLVED, null, null, null)).containsExactly("Printer offline");
        assertThat(titlesMatching(null, TicketPriority.HIGH, null, null)).containsExactly("VPN keeps dropping");
        assertThat(titlesMatching(null, null, TicketCategory.PRINTING, null)).containsExactly("Printer offline");
        assertThat(titlesMatching(TicketStatus.OPEN, TicketPriority.HIGH, TicketCategory.NETWORK_VPN, null))
                .containsExactly("VPN keeps dropping");
        assertThat(titlesMatching(TicketStatus.RESOLVED, TicketPriority.HIGH, null, null)).isEmpty();
    }

    @Test
    void searchMatchesTextInTheTitleOrDescriptionIgnoringCase() {
        save("Cannot sign in to Outlook", "It keeps asking for my password.", TicketPriority.MEDIUM, RAISED_AT);
        save("Locked out", "My PASSWORD expired over the weekend.", TicketPriority.MEDIUM, RAISED_AT);
        save("Printer offline", "Shows as offline.", TicketPriority.MEDIUM, RAISED_AT);

        assertThat(titlesMatching(null, null, null, "password"))
                .containsExactlyInAnyOrder("Cannot sign in to Outlook", "Locked out");
        assertThat(titlesMatching(null, null, null, "  OUTLOOK ")).containsExactly("Cannot sign in to Outlook");
        assertThat(titlesMatching(null, null, null, "teams")).isEmpty();
    }

    @Test
    void searchTreatsPercentAndUnderscoreAsPlainText() {
        save("Disk at 100% on the file server", "Low disk space warning.", TicketPriority.HIGH, RAISED_AT);
        save("Shared drive is slow", "Opening files_2026 takes minutes.", TicketPriority.LOW, RAISED_AT);

        assertThat(titlesMatching(null, null, null, "100%")).containsExactly("Disk at 100% on the file server");
        assertThat(titlesMatching(null, null, null, "files_2026")).containsExactly("Shared drive is slow");
        assertThat(titlesMatching(null, null, null, "%")).containsExactly("Disk at 100% on the file server");
        assertThat(titlesMatching(null, null, null, "_")).containsExactly("Shared drive is slow");
    }

    @Test
    void savesTheAiTriageAndReadsItBack() {
        Ticket ticket = save("Printer offline", "The office printer shows as offline.", TicketPriority.MEDIUM,
                RAISED_AT);
        ticket.triageWithAi(TicketCategory.PRINTING, TicketPriority.HIGH, "1. Restart the print spooler.",
                List.of("printer-offline", "printer-add-network"), RAISED_AT.plus(Duration.ofMinutes(2)));
        entityManager.flush();
        entityManager.clear();

        Ticket found = tickets.findById(ticket.getId()).orElseThrow();

        assertThat(found.getTriageSource()).isEqualTo(TriageSource.AI);
        assertThat(found.getKbArticleIds()).containsExactly("printer-offline", "printer-add-network");
    }
}
