package com.upwardforge.helpdesk.ticket.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import com.upwardforge.helpdesk.ticket.TicketPriority;

/** What a member of staff sends to raise a ticket. Priority is optional and defaults to MEDIUM. */
public record CreateTicketRequest(
        @NotBlank @Size(max = 200) String title,
        @NotBlank @Size(max = 4000) String description,
        @NotBlank @Size(max = 120) String requesterName,
        @NotBlank @Email @Size(max = 254) String requesterEmail,
        TicketPriority priority) {
}
