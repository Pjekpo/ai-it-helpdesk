package com.upwardforge.helpdesk.ai;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.upwardforge.helpdesk.ticket.EscalationLevel;
import com.upwardforge.helpdesk.ticket.InvalidTicketStateException;
import com.upwardforge.helpdesk.ticket.TicketCategory;
import com.upwardforge.helpdesk.ticket.TicketNotFoundException;
import com.upwardforge.helpdesk.ticket.TicketPriority;
import com.upwardforge.helpdesk.ticket.TicketStatus;
import com.upwardforge.helpdesk.ticket.TriageSource;
import com.upwardforge.helpdesk.ticket.dto.TicketResponse;

/**
 * Web layer tests for the AI endpoints: routing, JSON, validation and error responses.
 * Only the two controllers are loaded. The triage service is a mock.
 */
@WebMvcTest({TriageController.class, KnowledgeBaseController.class})
class AiTriageControllerTest {

    private static final Instant RAISED_AT = Instant.parse("2026-12-01T09:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private TriageService triage;

    @Test
    void autoTriageReturnsTheTriagedTicket() throws Exception {
        when(triage.autoTriage(7)).thenReturn(new TicketResponse(7L, "Printer offline",
                "The office printer shows as offline.", "Sam Carter", "sam@example.com",
                TicketCategory.PRINTING, TicketPriority.HIGH, TicketStatus.OPEN, EscalationLevel.L1, null,
                "1. Restart the print spooler.", TriageSource.AI, List.of("printer-offline"), null,
                RAISED_AT, RAISED_AT.plusSeconds(60), RAISED_AT.plusSeconds(3600), RAISED_AT.plusSeconds(28800),
                null, null, false, false));

        mockMvc.perform(post("/api/tickets/7/auto-triage"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(7))
                .andExpect(jsonPath("$.category").value("PRINTING"))
                .andExpect(jsonPath("$.priority").value("HIGH"))
                .andExpect(jsonPath("$.suggestedFix").value("1. Restart the print spooler."))
                .andExpect(jsonPath("$.triageSource").value("AI"))
                .andExpect(jsonPath("$.kbArticles[0]").value("printer-offline"));
    }

    @Test
    void autoTriageReturns503WhenAiIsNotConfigured() throws Exception {
        when(triage.autoTriage(7)).thenThrow(new AiNotConfiguredException());

        mockMvc.perform(post("/api/tickets/7/auto-triage"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("AI triage is not configured on this server."));
    }

    @Test
    void autoTriageReturns502WhenTheAiCallFails() throws Exception {
        when(triage.autoTriage(7)).thenThrow(new AiServiceException("Azure OpenAI returned HTTP 429."));

        mockMvc.perform(post("/api/tickets/7/auto-triage"))
                .andExpect(status().isBadGateway())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Azure OpenAI returned HTTP 429."));
    }

    @Test
    void autoTriageReturns409ForAResolvedTicket() throws Exception {
        when(triage.autoTriage(7))
                .thenThrow(new InvalidTicketStateException("Ticket 7 is resolved and cannot be triaged"));

        mockMvc.perform(post("/api/tickets/7/auto-triage"))
                .andExpect(status().isConflict());
    }

    @Test
    void autoTriageReturns404ForAnUnknownTicket() throws Exception {
        when(triage.autoTriage(404)).thenThrow(new TicketNotFoundException(404));

        mockMvc.perform(post("/api/tickets/404/auto-triage"))
                .andExpect(status().isNotFound());
    }

    @Test
    void knowledgeBaseSearchReturnsTheArticles() throws Exception {
        when(triage.searchKnowledgeBase("printer offline", 3)).thenReturn(List.of(
                new KbArticle("printer-offline", "Printer shows as offline", "PRINTING",
                        "Restart the print spooler.")));

        mockMvc.perform(get("/api/kb/search").param("q", "printer offline"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value("printer-offline"))
                .andExpect(jsonPath("$[0].title").value("Printer shows as offline"))
                .andExpect(jsonPath("$[0].category").value("PRINTING"))
                .andExpect(jsonPath("$[0].content").value("Restart the print spooler."));
    }

    @ParameterizedTest
    @ValueSource(strings = {"?q=", "", "?q=printer&limit=0", "?q=printer&limit=11", "?q=printer&limit=two"})
    void knowledgeBaseSearchRejectsBadInputWithoutSearching(String query) throws Exception {
        mockMvc.perform(get("/api/kb/search" + query))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(triage);
    }

    @Test
    void knowledgeBaseSearchRejectsAQueryThatIsOnlySpaces() throws Exception {
        mockMvc.perform(get("/api/kb/search").param("q", "   "))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(triage);
    }

    @Test
    void knowledgeBaseSearchRejectsAVeryLongQuery() throws Exception {
        mockMvc.perform(get("/api/kb/search").param("q", "a".repeat(501)))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(triage);
    }
}
