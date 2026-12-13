package com.upwardforge.helpdesk.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.upwardforge.helpdesk.ticket.EscalationLevel;
import com.upwardforge.helpdesk.ticket.InvalidTicketStateException;
import com.upwardforge.helpdesk.ticket.TicketCategory;
import com.upwardforge.helpdesk.ticket.TicketNotFoundException;
import com.upwardforge.helpdesk.ticket.TicketPriority;
import com.upwardforge.helpdesk.ticket.TicketService;
import com.upwardforge.helpdesk.ticket.TicketStatus;
import com.upwardforge.helpdesk.ticket.dto.TicketResponse;

/** Unit tests for the triage steps, with the ticket service, the knowledge base and the model mocked. */
@ExtendWith(MockitoExtension.class)
class TriageServiceTest {

    private static final Instant RAISED_AT = Instant.parse("2026-12-01T09:00:00Z");
    private static final KbArticle PRINTER_OFFLINE =
            new KbArticle("printer-offline", "Printer shows as offline", "PRINTING", "Restart the print spooler.");
    private static final KbArticle PRINTER_ADD =
            new KbArticle("printer-add-network", "Add a network printer", "PRINTING", "Add the printer by name.");

    @Mock
    private TicketService tickets;

    @Mock
    private KnowledgeBase knowledgeBase;

    @Mock
    private TriageModel model;

    private TriageService service;

    @BeforeEach
    void setUp() {
        service = new TriageService(tickets, knowledgeBase, model);
    }

    private static TicketResponse ticket(TicketStatus status) {
        return new TicketResponse(7L, "Printer offline", "The office printer shows as offline.",
                "Sam Carter", "sam@example.com", null, TicketPriority.MEDIUM, status, EscalationLevel.L1,
                null, null, null, List.of(), null, RAISED_AT, RAISED_AT, RAISED_AT.plusSeconds(14400),
                RAISED_AT.plusSeconds(86400), null, null, false, false);
    }

    @Test
    void searchesWithTheTicketTextThenSavesWhatTheModelSuggests() {
        TicketResponse triaged = ticket(TicketStatus.OPEN);
        when(tickets.get(7)).thenReturn(ticket(TicketStatus.OPEN));
        when(knowledgeBase.search("Printer offline\nThe office printer shows as offline.", 3))
                .thenReturn(List.of(PRINTER_OFFLINE, PRINTER_ADD));
        when(model.suggest("Printer offline", "The office printer shows as offline.",
                List.of(PRINTER_OFFLINE, PRINTER_ADD)))
                .thenReturn(new TriageSuggestion(TicketCategory.PRINTING, TicketPriority.HIGH,
                        "1. Restart the print spooler.", List.of("printer-offline")));
        when(tickets.applyAiTriage(7, TicketCategory.PRINTING, TicketPriority.HIGH,
                "1. Restart the print spooler.", List.of("printer-offline"))).thenReturn(triaged);

        assertThat(service.autoTriage(7)).isSameAs(triaged);
    }

    @Test
    void articleIdsTheModelWasNeverShownAreDropped() {
        when(tickets.get(7)).thenReturn(ticket(TicketStatus.OPEN));
        when(knowledgeBase.search(anyString(), anyInt())).thenReturn(List.of(PRINTER_OFFLINE));
        when(model.suggest(anyString(), anyString(), any()))
                .thenReturn(new TriageSuggestion(TicketCategory.PRINTING, TicketPriority.HIGH, "Fix",
                        List.of("printer-offline", "made-up-article", "printer-offline")));

        service.autoTriage(7);

        verify(tickets).applyAiTriage(7, TicketCategory.PRINTING, TicketPriority.HIGH, "Fix",
                List.of("printer-offline"));
    }

    @Test
    void aTicketWithNoMatchingArticlesIsStillTriaged() {
        when(tickets.get(7)).thenReturn(ticket(TicketStatus.OPEN));
        when(knowledgeBase.search(anyString(), anyInt())).thenReturn(List.of());
        when(model.suggest(anyString(), anyString(), any()))
                .thenReturn(new TriageSuggestion(TicketCategory.OTHER, TicketPriority.LOW,
                        "No knowledge base article matches. A person needs to look at this ticket.", List.of()));

        service.autoTriage(7);

        verify(tickets).applyAiTriage(7, TicketCategory.OTHER, TicketPriority.LOW,
                "No knowledge base article matches. A person needs to look at this ticket.", List.of());
    }

    @Test
    void aResolvedTicketIsRejectedBeforeAnyAiCallIsMade() {
        when(tickets.get(7)).thenReturn(ticket(TicketStatus.RESOLVED));

        assertThatThrownBy(() -> service.autoTriage(7))
                .isInstanceOf(InvalidTicketStateException.class)
                .hasMessageContaining("resolved");
        verifyNoInteractions(knowledgeBase, model);
    }

    @Test
    void anUnknownTicketIsReportedAndNoAiCallIsMade() {
        when(tickets.get(404)).thenThrow(new TicketNotFoundException(404));

        assertThatThrownBy(() -> service.autoTriage(404)).isInstanceOf(TicketNotFoundException.class);
        verifyNoInteractions(knowledgeBase, model);
    }

    @Test
    void nothingIsSavedWhenTheModelFails() {
        when(tickets.get(7)).thenReturn(ticket(TicketStatus.OPEN));
        when(knowledgeBase.search(anyString(), anyInt())).thenReturn(List.of(PRINTER_OFFLINE));
        when(model.suggest(anyString(), anyString(), any()))
                .thenThrow(new AiServiceException("Azure OpenAI returned HTTP 429."));

        assertThatThrownBy(() -> service.autoTriage(7)).isInstanceOf(AiServiceException.class);
        verify(tickets, never()).applyAiTriage(anyLong(), any(), any(), any(), any());
    }

    @Test
    void theKnowledgeBaseCanBeSearchedDirectly() {
        when(knowledgeBase.search("printer offline", 2)).thenReturn(List.of(PRINTER_OFFLINE));

        assertThat(service.searchKnowledgeBase("printer offline", 2)).containsExactly(PRINTER_OFFLINE);
    }
}
