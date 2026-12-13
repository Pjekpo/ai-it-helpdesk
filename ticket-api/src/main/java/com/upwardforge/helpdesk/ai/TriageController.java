package com.upwardforge.helpdesk.ai;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.upwardforge.helpdesk.ticket.dto.TicketResponse;

/** The AI triage endpoint. It sits beside the manual one: PUT /api/tickets/{id}/triage. */
@RestController
@RequestMapping("/api/tickets")
@Tag(name = "AI triage")
public class TriageController {

    private final TriageService triage;

    public TriageController(TriageService triage) {
        this.triage = triage;
    }

    @PostMapping("/{id}/auto-triage")
    @Operation(operationId = "autoTriageTicket",
            summary = "Let the AI set the category, priority and suggested fix from the knowledge base")
    public TicketResponse autoTriage(@PathVariable long id) {
        return triage.autoTriage(id);
    }
}
