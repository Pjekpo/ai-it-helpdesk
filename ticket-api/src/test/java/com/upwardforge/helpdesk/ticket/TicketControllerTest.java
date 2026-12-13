package com.upwardforge.helpdesk.ticket;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.upwardforge.helpdesk.ticket.dto.AssignRequest;
import com.upwardforge.helpdesk.ticket.dto.PagedResponse;
import com.upwardforge.helpdesk.ticket.dto.ResolveRequest;
import com.upwardforge.helpdesk.ticket.dto.TicketResponse;

/**
 * Web layer tests: routing, JSON, validation and error responses.
 * Only the controller is loaded. The service is a mock.
 */
@WebMvcTest(TicketController.class)
class TicketControllerTest {

    private static final Instant RAISED_AT = Instant.parse("2026-12-01T09:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private TicketService service;

    private static TicketResponse ticket(long id, TicketStatus status, EscalationLevel level) {
        return new TicketResponse(id, "Cannot sign in to Outlook", "Outlook keeps asking for my password.",
                "Amara Lewis", "amara@example.com", TicketCategory.EMAIL, TicketPriority.HIGH, status, level,
                null, null, null, List.of(), null, RAISED_AT, RAISED_AT, RAISED_AT.plusSeconds(3600),
                RAISED_AT.plusSeconds(28800),
                null, null, false, false);
    }

    @Test
    void createReturns201AndPointsToTheNewTicket() throws Exception {
        when(service.create(any())).thenReturn(ticket(7, TicketStatus.OPEN, EscalationLevel.L1));

        mockMvc.perform(post("/api/tickets").contentType(MediaType.APPLICATION_JSON).content("""
                        {
                          "title": "Cannot sign in to Outlook",
                          "description": "Outlook keeps asking for my password.",
                          "requesterName": "Amara Lewis",
                          "requesterEmail": "amara@example.com",
                          "priority": "HIGH"
                        }"""))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/api/tickets/7"))
                .andExpect(jsonPath("$.id").value(7))
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.responseDueAt").value("2026-12-01T10:00:00Z"));
    }

    @Test
    void createRejectsInvalidInputAndNamesEachField() throws Exception {
        mockMvc.perform(post("/api/tickets").contentType(MediaType.APPLICATION_JSON).content("""
                        {
                          "title": " ",
                          "description": "Outlook keeps asking for my password.",
                          "requesterName": "Amara Lewis",
                          "requesterEmail": "not-an-email"
                        }"""))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors.title").exists())
                .andExpect(jsonPath("$.errors.requesterEmail").exists())
                .andExpect(jsonPath("$.errors.description").doesNotExist());

        verifyNoInteractions(service);
    }

    @Test
    void createRejectsAnUnknownPriority() throws Exception {
        mockMvc.perform(post("/api/tickets").contentType(MediaType.APPLICATION_JSON).content("""
                        {
                          "title": "Cannot sign in to Outlook",
                          "description": "Outlook keeps asking for my password.",
                          "requesterName": "Amara Lewis",
                          "requesterEmail": "amara@example.com",
                          "priority": "SUPER_URGENT"
                        }"""))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(service);
    }

    @Test
    void getReturnsTheTicket() throws Exception {
        when(service.get(7)).thenReturn(ticket(7, TicketStatus.OPEN, EscalationLevel.L1));

        mockMvc.perform(get("/api/tickets/7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Cannot sign in to Outlook"))
                .andExpect(jsonPath("$.category").value("EMAIL"));
    }

    @Test
    void getReturns404WhenTheTicketDoesNotExist() throws Exception {
        when(service.get(99)).thenThrow(new TicketNotFoundException(99));

        mockMvc.perform(get("/api/tickets/99"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("No ticket with id 99"));
    }

    @Test
    void searchPassesEveryFilterToTheService() throws Exception {
        when(service.search(TicketStatus.OPEN, TicketPriority.URGENT, TicketCategory.EMAIL, "outlook", 2, 10))
                .thenReturn(new PagedResponse<>(
                        List.of(ticket(7, TicketStatus.OPEN, EscalationLevel.L1)), 2, 10, 21, 3));

        mockMvc.perform(get("/api/tickets")
                        .param("status", "OPEN").param("priority", "URGENT").param("category", "EMAIL")
                        .param("q", "outlook").param("page", "2").param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(7))
                .andExpect(jsonPath("$.page").value(2))
                .andExpect(jsonPath("$.totalItems").value(21))
                .andExpect(jsonPath("$.totalPages").value(3));
    }

    @Test
    void searchDefaultsToTheFirstPageOfTwenty() throws Exception {
        when(service.search(null, null, null, null, 0, 20))
                .thenReturn(new PagedResponse<>(List.of(), 0, 20, 0, 0));

        mockMvc.perform(get("/api/tickets"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());

        verify(service).search(null, null, null, null, 0, 20);
    }

    @Test
    void searchRejectsAnUnknownStatus() throws Exception {
        mockMvc.perform(get("/api/tickets").param("status", "ON_HOLD"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(service);
    }

    @Test
    void searchRejectsAPageSizeOver100() throws Exception {
        mockMvc.perform(get("/api/tickets").param("size", "101"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(service);
    }

    @Test
    void triageNeedsBothCategoryAndPriority() throws Exception {
        mockMvc.perform(put("/api/tickets/7/triage").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.category").exists())
                .andExpect(jsonPath("$.errors.priority").exists());

        verifyNoInteractions(service);
    }

    @Test
    void assignReturnsTheUpdatedTicket() throws Exception {
        when(service.assign(eq(7L), eq(new AssignRequest("Praise"))))
                .thenReturn(ticket(7, TicketStatus.IN_PROGRESS, EscalationLevel.L1));

        mockMvc.perform(post("/api/tickets/7/assign").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"assignee": "Praise"}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"));
    }

    @Test
    void escalateReturnsTheUpdatedTicket() throws Exception {
        when(service.escalate(7)).thenReturn(ticket(7, TicketStatus.OPEN, EscalationLevel.L2));

        mockMvc.perform(post("/api/tickets/7/escalate"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.escalationLevel").value("L2"));
    }

    @Test
    void resolveNeedsResolutionNotes() throws Exception {
        mockMvc.perform(post("/api/tickets/7/resolve").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"resolutionNotes": ""}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.resolutionNotes").exists());

        verifyNoInteractions(service);
    }

    @Test
    void resolveReturns409WhenTheTicketIsAlreadyResolved() throws Exception {
        when(service.resolve(eq(7L), any(ResolveRequest.class)))
                .thenThrow(new InvalidTicketStateException("Ticket 7 is resolved and cannot be resolved again"));

        mockMvc.perform(post("/api/tickets/7/resolve").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"resolutionNotes": "Cleared the cached credentials."}"""))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Ticket 7 is resolved and cannot be resolved again"));
    }
}
