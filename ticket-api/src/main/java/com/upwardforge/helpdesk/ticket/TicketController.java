package com.upwardforge.helpdesk.ticket;

import java.net.URI;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import com.upwardforge.helpdesk.ticket.dto.AssignRequest;
import com.upwardforge.helpdesk.ticket.dto.CreateTicketRequest;
import com.upwardforge.helpdesk.ticket.dto.PagedResponse;
import com.upwardforge.helpdesk.ticket.dto.ResolveRequest;
import com.upwardforge.helpdesk.ticket.dto.TicketResponse;
import com.upwardforge.helpdesk.ticket.dto.TriageRequest;

/** HTTP endpoints for tickets. Each method checks the input and hands over to {@link TicketService}. */
@RestController
@RequestMapping("/api/tickets")
@Tag(name = "Tickets")
public class TicketController {

    private final TicketService service;

    public TicketController(TicketService service) {
        this.service = service;
    }

    @PostMapping
    @Operation(operationId = "createTicket", summary = "Raise a new ticket")
    @ApiResponse(responseCode = "201", description = "Created")
    public ResponseEntity<TicketResponse> create(@Valid @RequestBody CreateTicketRequest request) {
        TicketResponse created = service.create(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);
    }

    @GetMapping
    @Operation(operationId = "searchTickets",
            summary = "Search tickets, newest first. Every filter is optional. q matches the title or description")
    public PagedResponse<TicketResponse> search(
            @RequestParam(required = false) TicketStatus status,
            @RequestParam(required = false) TicketPriority priority,
            @RequestParam(required = false) TicketCategory category,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return service.search(status, priority, category, q, page, size);
    }

    @GetMapping("/{id}")
    @Operation(operationId = "getTicket", summary = "Get one ticket")
    public TicketResponse get(@PathVariable long id) {
        return service.get(id);
    }

    @PutMapping("/{id}/triage")
    @Operation(operationId = "triageTicket", summary = "Set the category, priority and suggested fix")
    public TicketResponse triage(@PathVariable long id, @Valid @RequestBody TriageRequest request) {
        return service.triage(id, request);
    }

    @PostMapping("/{id}/assign")
    @Operation(operationId = "assignTicket", summary = "Assign the ticket and mark it in progress")
    public TicketResponse assign(@PathVariable long id, @Valid @RequestBody AssignRequest request) {
        return service.assign(id, request);
    }

    @PostMapping("/{id}/escalate")
    @Operation(operationId = "escalateTicket", summary = "Move the ticket up one escalation level")
    public TicketResponse escalate(@PathVariable long id) {
        return service.escalate(id);
    }

    @PostMapping("/{id}/resolve")
    @Operation(operationId = "resolveTicket", summary = "Resolve the ticket with a note saying what fixed it")
    public TicketResponse resolve(@PathVariable long id, @Valid @RequestBody ResolveRequest request) {
        return service.resolve(id, request);
    }
}
