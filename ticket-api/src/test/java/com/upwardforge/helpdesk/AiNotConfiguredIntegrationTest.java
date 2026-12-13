package com.upwardforge.helpdesk;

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
 * Starts the whole application with the AI settings blank, which is how it runs before
 * scripts/deploy_ai.py has been used. The AI endpoints answer 503 and everything else still works.
 */
@SpringBootTest(properties = {
        "helpdesk.ai.openai.endpoint=", "helpdesk.ai.openai.api-key=",
        "helpdesk.ai.search.endpoint=", "helpdesk.ai.search.api-key="})
@AutoConfigureMockMvc
class AiNotConfiguredIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void aiEndpointsAnswer503AndTheTicketCanStillBeTriagedByHand() throws Exception {
        String created = mockMvc.perform(post("/api/tickets").contentType(MediaType.APPLICATION_JSON).content("""
                        {
                          "title": "Printer offline",
                          "description": "The office printer shows as offline.",
                          "requesterName": "Sam Carter",
                          "requesterEmail": "sam@example.com"
                        }"""))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        int id = JsonPath.read(created, "$.id");

        mockMvc.perform(post("/api/tickets/" + id + "/auto-triage"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.detail").value("AI triage is not configured on this server."));

        mockMvc.perform(get("/api/kb/search").param("q", "printer offline"))
                .andExpect(status().isServiceUnavailable());

        mockMvc.perform(put("/api/tickets/" + id + "/triage").contentType(MediaType.APPLICATION_JSON).content("""
                        {"category": "PRINTING", "priority": "HIGH", "suggestedFix": "Restart the print spooler."}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.triageSource").value("MANUAL"))
                .andExpect(jsonPath("$.kbArticles.length()").value(0));
    }

    @Test
    void anUnknownTicketStillReturns404NotA503() throws Exception {
        mockMvc.perform(post("/api/tickets/999999/auto-triage"))
                .andExpect(status().isNotFound());
    }
}
