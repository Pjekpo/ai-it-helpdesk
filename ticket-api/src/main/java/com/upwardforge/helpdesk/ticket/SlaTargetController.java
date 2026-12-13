package com.upwardforge.helpdesk.ticket;

import java.util.Arrays;
import java.util.List;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.upwardforge.helpdesk.ticket.dto.SlaTargetResponse;

/** Publishes the response and resolution targets, so clients can show them without hard-coding. */
@RestController
@RequestMapping("/api/sla-targets")
@Tag(name = "SLA targets")
public class SlaTargetController {

    @GetMapping
    @Operation(operationId = "listSlaTargets", summary = "Response and resolution targets for each priority")
    public List<SlaTargetResponse> list() {
        return Arrays.stream(TicketPriority.values()).map(SlaTargetResponse::from).toList();
    }
}
