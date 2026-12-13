package com.upwardforge.helpdesk.ticket.dto;

import com.upwardforge.helpdesk.ticket.TicketPriority;

/** The response and resolution targets for one priority, in minutes. */
public record SlaTargetResponse(TicketPriority priority, long responseMinutes, long resolutionMinutes) {

    public static SlaTargetResponse from(TicketPriority priority) {
        return new SlaTargetResponse(priority,
                priority.responseTarget().toMinutes(),
                priority.resolutionTarget().toMinutes());
    }
}
