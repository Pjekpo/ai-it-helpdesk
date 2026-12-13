package com.upwardforge.helpdesk.ticket;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

/** Plain unit tests for the ticket rules. No Spring, no database. */
class TicketTest {

    private static final Instant RAISED_AT = Instant.parse("2026-12-01T09:00:00Z");

    private static Ticket newTicket(TicketPriority priority) {
        return Ticket.open("Printer offline", "The office printer shows as offline.",
                "Sam Carter", "sam@example.com", priority, RAISED_AT);
    }

    private static Instant after(Duration duration) {
        return RAISED_AT.plus(duration);
    }

    @Test
    void newTicketIsOpenAtLevelOneAndNotYetTriaged() {
        Ticket ticket = newTicket(TicketPriority.MEDIUM);

        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.OPEN);
        assertThat(ticket.getEscalationLevel()).isEqualTo(EscalationLevel.L1);
        assertThat(ticket.getCategory()).isNull();
        assertThat(ticket.getAssignedTo()).isNull();
        assertThat(ticket.getCreatedAt()).isEqualTo(RAISED_AT);
        assertThat(ticket.getUpdatedAt()).isEqualTo(RAISED_AT);
    }

    @ParameterizedTest
    @EnumSource(TicketPriority.class)
    void deadlinesAreSetFromThePriority(TicketPriority priority) {
        Ticket ticket = newTicket(priority);

        assertThat(ticket.getResponseDueAt()).isEqualTo(after(priority.responseTarget()));
        assertThat(ticket.getResolutionDueAt()).isEqualTo(after(priority.resolutionTarget()));
    }

    @ParameterizedTest
    @CsvSource({
            "LOW,    480, 4320",
            "MEDIUM, 240, 1440",
            "HIGH,    60,  480",
            "URGENT,  15,  240"
    })
    void targetsMatchThePublishedTable(TicketPriority priority, long responseMinutes, long resolutionMinutes) {
        assertThat(priority.responseTarget()).isEqualTo(Duration.ofMinutes(responseMinutes));
        assertThat(priority.resolutionTarget()).isEqualTo(Duration.ofMinutes(resolutionMinutes));
    }

    @Test
    void triageSetsTheCategoryAndMovesTheDeadlines() {
        Ticket ticket = newTicket(TicketPriority.MEDIUM);
        Instant triagedAt = after(Duration.ofMinutes(5));

        ticket.triage(TicketCategory.PRINTING, TicketPriority.URGENT, "Restart the print spooler.", triagedAt);

        assertThat(ticket.getCategory()).isEqualTo(TicketCategory.PRINTING);
        assertThat(ticket.getPriority()).isEqualTo(TicketPriority.URGENT);
        assertThat(ticket.getSuggestedFix()).isEqualTo("Restart the print spooler.");
        assertThat(ticket.getUpdatedAt()).isEqualTo(triagedAt);
        // Deadlines run from when the ticket was raised, not from when it was triaged.
        assertThat(ticket.getResponseDueAt()).isEqualTo(after(Duration.ofMinutes(15)));
        assertThat(ticket.getResolutionDueAt()).isEqualTo(after(Duration.ofHours(4)));
    }

    @Test
    void firstAssignmentCountsAsTheFirstResponse() {
        Ticket ticket = newTicket(TicketPriority.HIGH);
        Instant assignedAt = after(Duration.ofMinutes(20));

        ticket.assignTo("Praise", assignedAt);

        assertThat(ticket.getAssignedTo()).isEqualTo("Praise");
        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.IN_PROGRESS);
        assertThat(ticket.getFirstRespondedAt()).isEqualTo(assignedAt);
    }

    @Test
    void reassigningKeepsTheOriginalFirstResponseTime() {
        Ticket ticket = newTicket(TicketPriority.HIGH);
        Instant firstAssignedAt = after(Duration.ofMinutes(20));
        ticket.assignTo("Praise", firstAssignedAt);

        ticket.assignTo("Jordan", after(Duration.ofHours(2)));

        assertThat(ticket.getAssignedTo()).isEqualTo("Jordan");
        assertThat(ticket.getFirstRespondedAt()).isEqualTo(firstAssignedAt);
    }

    @Test
    void escalatesOneLevelAtATimeAndStopsAtLevelThree() {
        Ticket ticket = newTicket(TicketPriority.HIGH);

        ticket.escalate(after(Duration.ofMinutes(30)));
        assertThat(ticket.getEscalationLevel()).isEqualTo(EscalationLevel.L2);

        ticket.escalate(after(Duration.ofMinutes(60)));
        assertThat(ticket.getEscalationLevel()).isEqualTo(EscalationLevel.L3);

        assertThatThrownBy(() -> ticket.escalate(after(Duration.ofMinutes(90))))
                .isInstanceOf(InvalidTicketStateException.class)
                .hasMessageContaining("highest escalation level");
        assertThat(ticket.getEscalationLevel()).isEqualTo(EscalationLevel.L3);
    }

    @Test
    void resolvingRecordsTheNotesAndTheTime() {
        Ticket ticket = newTicket(TicketPriority.MEDIUM);
        ticket.assignTo("Praise", after(Duration.ofMinutes(10)));
        Instant resolvedAt = after(Duration.ofHours(1));

        ticket.resolve("Reset the password in the Microsoft 365 admin centre.", resolvedAt);

        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.RESOLVED);
        assertThat(ticket.getResolutionNotes()).isEqualTo("Reset the password in the Microsoft 365 admin centre.");
        assertThat(ticket.getResolvedAt()).isEqualTo(resolvedAt);
        assertThat(ticket.getFirstRespondedAt()).isEqualTo(after(Duration.ofMinutes(10)));
    }

    @Test
    void resolvingAnUnassignedTicketAlsoCountsAsTheFirstResponse() {
        Ticket ticket = newTicket(TicketPriority.MEDIUM);
        Instant resolvedAt = after(Duration.ofMinutes(30));

        ticket.resolve("Fixed over the phone.", resolvedAt);

        assertThat(ticket.getFirstRespondedAt()).isEqualTo(resolvedAt);
    }

    @Test
    void aResolvedTicketCannotBeChanged() {
        Ticket ticket = newTicket(TicketPriority.MEDIUM);
        ticket.resolve("Fixed.", after(Duration.ofMinutes(30)));
        Instant later = after(Duration.ofHours(1));

        assertThatThrownBy(() -> ticket.triage(TicketCategory.EMAIL, TicketPriority.HIGH, null, later))
                .isInstanceOf(InvalidTicketStateException.class);
        assertThatThrownBy(() -> ticket.assignTo("Praise", later))
                .isInstanceOf(InvalidTicketStateException.class);
        assertThatThrownBy(() -> ticket.escalate(later))
                .isInstanceOf(InvalidTicketStateException.class);
        assertThatThrownBy(() -> ticket.resolve("Fixed again.", later))
                .isInstanceOf(InvalidTicketStateException.class);
    }

    @Test
    void responseIsBreachedOnceTheDeadlinePassesWithNoResponse() {
        Ticket ticket = newTicket(TicketPriority.URGENT);

        assertThat(ticket.isResponseBreached(after(Duration.ofMinutes(15)))).isFalse();
        assertThat(ticket.isResponseBreached(after(Duration.ofMinutes(16)))).isTrue();
    }

    @Test
    void responseInTimeIsNeverBreachedHoweverLateItIsChecked() {
        Ticket ticket = newTicket(TicketPriority.URGENT);
        ticket.assignTo("Praise", after(Duration.ofMinutes(10)));

        assertThat(ticket.isResponseBreached(after(Duration.ofDays(30)))).isFalse();
    }

    @Test
    void lateResponseStaysBreached() {
        Ticket ticket = newTicket(TicketPriority.URGENT);
        ticket.assignTo("Praise", after(Duration.ofMinutes(40)));

        assertThat(ticket.isResponseBreached(after(Duration.ofMinutes(41)))).isTrue();
    }

    @Test
    void resolutionIsBreachedWhenTheTicketIsResolvedAfterTheDeadline() {
        Ticket onTime = newTicket(TicketPriority.URGENT);
        onTime.resolve("Fixed.", after(Duration.ofHours(3)));
        Ticket late = newTicket(TicketPriority.URGENT);
        late.resolve("Fixed.", after(Duration.ofHours(5)));
        Instant muchLater = after(Duration.ofDays(30));

        assertThat(onTime.isResolutionBreached(muchLater)).isFalse();
        assertThat(late.isResolutionBreached(muchLater)).isTrue();
    }

    @Test
    void anOpenTicketBreachesResolutionOnceTheDeadlinePasses() {
        Ticket ticket = newTicket(TicketPriority.URGENT);

        assertThat(ticket.isResolutionBreached(after(Duration.ofHours(4)))).isFalse();
        assertThat(ticket.isResolutionBreached(after(Duration.ofHours(4)).plusSeconds(1))).isTrue();
    }

    @Test
    void aNewTicketHasNoTriageSource() {
        Ticket ticket = newTicket(TicketPriority.MEDIUM);

        assertThat(ticket.getTriageSource()).isNull();
        assertThat(ticket.getKbArticleIds()).isEmpty();
    }

    @Test
    void manualTriageIsRecordedAsManual() {
        Ticket ticket = newTicket(TicketPriority.MEDIUM);

        ticket.triage(TicketCategory.PRINTING, TicketPriority.HIGH, "Restart the print spooler.",
                after(Duration.ofMinutes(5)));

        assertThat(ticket.getTriageSource()).isEqualTo(TriageSource.MANUAL);
        assertThat(ticket.getKbArticleIds()).isEmpty();
    }

    @Test
    void aiTriageRecordsTheArticlesItUsedAndMovesTheDeadlines() {
        Ticket ticket = newTicket(TicketPriority.MEDIUM);

        ticket.triageWithAi(TicketCategory.PRINTING, TicketPriority.HIGH, "1. Restart the print spooler.",
                List.of("printer-offline", "printer-add-network"), after(Duration.ofMinutes(5)));

        assertThat(ticket.getTriageSource()).isEqualTo(TriageSource.AI);
        assertThat(ticket.getKbArticleIds()).containsExactly("printer-offline", "printer-add-network");
        assertThat(ticket.getCategory()).isEqualTo(TicketCategory.PRINTING);
        assertThat(ticket.getSuggestedFix()).isEqualTo("1. Restart the print spooler.");
        assertThat(ticket.getResponseDueAt()).isEqualTo(after(Duration.ofHours(1)));
        assertThat(ticket.getUpdatedAt()).isEqualTo(after(Duration.ofMinutes(5)));
    }

    @Test
    void aPersonCanOverrideTheAiAndTheArticleListIsCleared() {
        Ticket ticket = newTicket(TicketPriority.MEDIUM);
        ticket.triageWithAi(TicketCategory.PRINTING, TicketPriority.HIGH, "1. Restart the print spooler.",
                List.of("printer-offline"), after(Duration.ofMinutes(5)));

        ticket.triage(TicketCategory.HARDWARE, TicketPriority.LOW, "Replace the toner.", after(Duration.ofMinutes(9)));

        assertThat(ticket.getTriageSource()).isEqualTo(TriageSource.MANUAL);
        assertThat(ticket.getKbArticleIds()).isEmpty();
        assertThat(ticket.getCategory()).isEqualTo(TicketCategory.HARDWARE);
    }

    @Test
    void aResolvedTicketCannotBeTriagedByTheAi() {
        Ticket ticket = newTicket(TicketPriority.MEDIUM);
        ticket.resolve("Fixed.", after(Duration.ofMinutes(10)));

        assertThatThrownBy(() -> ticket.triageWithAi(TicketCategory.PRINTING, TicketPriority.HIGH, "Fix",
                List.of(), after(Duration.ofMinutes(11))))
                .isInstanceOf(InvalidTicketStateException.class);
    }
}
