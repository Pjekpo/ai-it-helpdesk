package com.upwardforge.helpdesk;

import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Starts the whole application (controller, service, JPA, Flyway, H2) and walks one ticket
 * through its full life over HTTP.
 */
@SpringBootTest
@AutoConfigureMockMvc
class TicketApiIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void aTicketCanBeRaisedTriagedAssignedEscalatedAndResolved() throws Exception {
        String created = mockMvc.perform(post("/api/tickets").contentType(MediaType.APPLICATION_JSON).content("""
                        {
                          "title": "MFA code never arrives",
                          "description": "I changed my phone and the Authenticator app no longer shows my account.",
                          "requesterName": "Amara Lewis",
                          "requesterEmail": "amara@example.com"
                        }"""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.priority").value("MEDIUM"))
                .andExpect(jsonPath("$.escalationLevel").value("L1"))
                .andExpect(jsonPath("$.category").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        int id = JsonPath.read(created, "$.id");
        String ticketUrl = "/api/tickets/" + id;

        mockMvc.perform(put(ticketUrl + "/triage").contentType(MediaType.APPLICATION_JSON).content("""
                        {
                          "category": "ACCOUNT_ACCESS",
                          "priority": "HIGH",
                          "suggestedFix": "Require the user to re-register MFA, then issue a temporary access pass."
                        }"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.category").value("ACCOUNT_ACCESS"))
                .andExpect(jsonPath("$.priority").value("HIGH"));

        mockMvc.perform(post(ticketUrl + "/assign").contentType(MediaType.APPLICATION_JSON).content("""
                        {"assignee": "Praise"}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.firstRespondedAt").isNotEmpty());

        mockMvc.perform(post(ticketUrl + "/escalate"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.escalationLevel").value("L2"));

        mockMvc.perform(post(ticketUrl + "/resolve").contentType(MediaType.APPLICATION_JSON).content("""
                        {"resolutionNotes": "Reset MFA in the Microsoft 365 admin centre and the user re-registered."}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESOLVED"))
                .andExpect(jsonPath("$.resolvedAt").isNotEmpty());

        // Everything was saved: a fresh read shows the final state.
        mockMvc.perform(get(ticketUrl))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESOLVED"))
                .andExpect(jsonPath("$.assignedTo").value("Praise"))
                .andExpect(jsonPath("$.escalationLevel").value("L2"))
                .andExpect(jsonPath("$.responseBreached").value(false))
                .andExpect(jsonPath("$.resolutionBreached").value(false));

        // Search finds it by status, category and text.
        mockMvc.perform(get("/api/tickets")
                        .param("status", "RESOLVED").param("category", "ACCOUNT_ACCESS").param("q", "authenticator"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].id", hasItem(id)));

        // A resolved ticket is closed to further changes.
        mockMvc.perform(post(ticketUrl + "/escalate"))
                .andExpect(status().isConflict());
    }

    @Test
    void anUnknownTicketReturns404() throws Exception {
        mockMvc.perform(get("/api/tickets/999999"))
                .andExpect(status().isNotFound());
    }

    @Test
    void slaTargetsArePublished() throws Exception {
        mockMvc.perform(get("/api/sla-targets"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[?(@.priority == 'URGENT')].responseMinutes", hasItem(15)))
                .andExpect(jsonPath("$[?(@.priority == 'URGENT')].resolutionMinutes", hasItem(240)));
    }

    @Test
    void theOpenApiFileListsTheTicketOperations() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/tickets'].post.operationId").value("createTicket"))
                // The file says what the API really returns: 201 for a new ticket, with the ticket in the body.
                .andExpect(jsonPath("$.paths['/api/tickets'].post.responses['201']").exists())
                .andExpect(jsonPath("$.paths['/api/tickets'].post.responses['200']").doesNotExist())
                .andExpect(jsonPath("$.paths['/api/tickets/{id}/resolve'].post.operationId").value("resolveTicket"));
    }
}
