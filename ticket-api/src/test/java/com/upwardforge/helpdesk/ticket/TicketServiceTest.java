package com.upwardforge.helpdesk.ticket;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

import com.upwardforge.helpdesk.ticket.dto.AssignRequest;
import com.upwardforge.helpdesk.ticket.dto.CreateTicketRequest;
import com.upwardforge.helpdesk.ticket.dto.PagedResponse;
import com.upwardforge.helpdesk.ticket.dto.ResolveRequest;
import com.upwardforge.helpdesk.ticket.dto.TicketResponse;
import com.upwardforge.helpdesk.ticket.dto.TriageRequest;

/** Unit tests for the service, with the repository mocked and the clock fixed. */
@ExtendWith(MockitoExtension.class)
class TicketServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-01T09:00:00Z");

    @Mock
    private TicketRepository tickets;

    private TicketService service;

    @BeforeEach
    void setUp() {
        service = new TicketService(tickets, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static Ticket existingTicket() {
        return Ticket.open("VPN keeps dropping", "The VPN disconnects every few minutes.",
                "Sam Carter", "sam@example.com", TicketPriority.MEDIUM, NOW.minus(Duration.ofHours(1)));
    }

    private void saveReturnsWhatItIsGiven() {
        when(tickets.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void createSavesAnOpenTicketWithMediumPriorityByDefault() {
        saveReturnsWhatItIsGiven();

        TicketResponse response = service.create(new CreateTicketRequest(
                "  VPN keeps dropping  ", "The VPN disconnects every few minutes.",
                "Sam Carter", "sam@example.com", null));

        ArgumentCaptor<Ticket> saved = ArgumentCaptor.forClass(Ticket.class);
        verify(tickets).save(saved.capture());
        assertThat(saved.getValue().getTitle()).isEqualTo("VPN keeps dropping");
        assertThat(saved.getValue().getCreatedAt()).isEqualTo(NOW);
        assertThat(response.status()).isEqualTo(TicketStatus.OPEN);
        assertThat(response.priority()).isEqualTo(TicketPriority.MEDIUM);
        assertThat(response.responseDueAt()).isEqualTo(NOW.plus(Duration.ofHours(4)));
        assertThat(response.responseBreached()).isFalse();
    }

    @Test
    void createKeepsTheRequestedPriority() {
        saveReturnsWhatItIsGiven();

        TicketResponse response = service.create(new CreateTicketRequest(
                "Server room alarm", "The alarm in the server room is going off.",
                "Sam Carter", "sam@example.com", TicketPriority.URGENT));

        assertThat(response.priority()).isEqualTo(TicketPriority.URGENT);
        assertThat(response.responseDueAt()).isEqualTo(NOW.plus(Duration.ofMinutes(15)));
    }

    @Test
    void getReportsWhetherTheDeadlinesHaveBeenMissed() {
        // Raised an hour ago as URGENT: the 15 minute response target has passed, the 4 hour one has not.
        Ticket ticket = Ticket.open("Server room alarm", "The alarm is going off.",
                "Sam Carter", "sam@example.com", TicketPriority.URGENT, NOW.minus(Duration.ofHours(1)));
        when(tickets.findById(5L)).thenReturn(Optional.of(ticket));

        TicketResponse response = service.get(5L);

        assertThat(response.responseBreached()).isTrue();
        assertThat(response.resolutionBreached()).isFalse();
    }

    @Test
    void getThrowsWhenTheTicketDoesNotExist() {
        when(tickets.findById(42L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(42L))
                .isInstanceOf(TicketNotFoundException.class)
                .hasMessage("No ticket with id 42");
    }

    @Test
    void triageUpdatesAndSavesTheTicket() {
        Ticket ticket = existingTicket();
        when(tickets.findById(1L)).thenReturn(Optional.of(ticket));
        saveReturnsWhatItIsGiven();

        TicketResponse response = service.triage(1L,
                new TriageRequest(TicketCategory.NETWORK_VPN, TicketPriority.HIGH, "Reinstall the VPN profile."));

        verify(tickets).save(ticket);
        assertThat(response.category()).isEqualTo(TicketCategory.NETWORK_VPN);
        assertThat(response.priority()).isEqualTo(TicketPriority.HIGH);
        assertThat(response.suggestedFix()).isEqualTo("Reinstall the VPN profile.");
        assertThat(response.updatedAt()).isEqualTo(NOW);
    }

    @Test
    void assignMarksTheTicketInProgress() {
        Ticket ticket = existingTicket();
        when(tickets.findById(1L)).thenReturn(Optional.of(ticket));
        saveReturnsWhatItIsGiven();

        TicketResponse response = service.assign(1L, new AssignRequest(" Praise "));

        assertThat(response.assignedTo()).isEqualTo("Praise");
        assertThat(response.status()).isEqualTo(TicketStatus.IN_PROGRESS);
        assertThat(response.firstRespondedAt()).isEqualTo(NOW);
    }

    @Test
    void escalateMovesTheTicketUpOneLevel() {
        Ticket ticket = existingTicket();
        when(tickets.findById(1L)).thenReturn(Optional.of(ticket));
        saveReturnsWhatItIsGiven();

        TicketResponse response = service.escalate(1L);

        assertThat(response.escalationLevel()).isEqualTo(EscalationLevel.L2);
    }

    @Test
    void resolveSavesTheResolvedTicket() {
        Ticket ticket = existingTicket();
        when(tickets.findById(1L)).thenReturn(Optional.of(ticket));
        saveReturnsWhatItIsGiven();

        TicketResponse response = service.resolve(1L, new ResolveRequest("Reinstalled the VPN profile."));

        verify(tickets).save(ticket);
        assertThat(response.status()).isEqualTo(TicketStatus.RESOLVED);
        assertThat(response.resolvedAt()).isEqualTo(NOW);
        assertThat(response.resolutionNotes()).isEqualTo("Reinstalled the VPN profile.");
    }

    @Test
    void anActionThatIsNotAllowedIsNotSaved() {
        Ticket ticket = existingTicket();
        ticket.resolve("Fixed.", NOW.minus(Duration.ofMinutes(10)));
        when(tickets.findById(1L)).thenReturn(Optional.of(ticket));

        assertThatThrownBy(() -> service.escalate(1L)).isInstanceOf(InvalidTicketStateException.class);

        verify(tickets, never()).save(any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void searchAsksForTheRequestedPageNewestFirst() {
        Pageable requested = PageRequest.of(1, 5);
        when(tickets.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(existingTicket()), requested, 6));

        PagedResponse<TicketResponse> result =
                service.search(TicketStatus.OPEN, null, null, "vpn", 1, 5);

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(tickets).findAll(any(Specification.class), pageable.capture());
        assertThat(pageable.getValue().getPageNumber()).isEqualTo(1);
        assertThat(pageable.getValue().getPageSize()).isEqualTo(5);
        assertThat(pageable.getValue().getSort().getOrderFor("createdAt").getDirection())
                .isEqualTo(Sort.Direction.DESC);
        assertThat(result.items()).hasSize(1);
        assertThat(result.page()).isEqualTo(1);
        assertThat(result.totalItems()).isEqualTo(6);
        assertThat(result.totalPages()).isEqualTo(2);
    }

    @Test
    void applyAiTriageSavesTheAiResultOnTheTicket() {
        Ticket ticket = existingTicket();
        when(tickets.findById(5L)).thenReturn(Optional.of(ticket));
        saveReturnsWhatItIsGiven();

        TicketResponse response = service.applyAiTriage(5, TicketCategory.NETWORK_VPN, TicketPriority.HIGH,
                "1. Reconnect the VPN.", List.of("vpn-cannot-connect"));

        verify(tickets).save(ticket);
        assertThat(response.triageSource()).isEqualTo(TriageSource.AI);
        assertThat(response.kbArticles()).containsExactly("vpn-cannot-connect");
        assertThat(response.category()).isEqualTo(TicketCategory.NETWORK_VPN);
        assertThat(response.priority()).isEqualTo(TicketPriority.HIGH);
        assertThat(response.suggestedFix()).isEqualTo("1. Reconnect the VPN.");
    }

    @Test
    void applyAiTriageOnAnUnknownTicketSavesNothing() {
        when(tickets.findById(404L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.applyAiTriage(404, TicketCategory.OTHER, TicketPriority.LOW, "Fix",
                List.of()))
                .isInstanceOf(TicketNotFoundException.class);
        verify(tickets, never()).save(any());
    }
}
