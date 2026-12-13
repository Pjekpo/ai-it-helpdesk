package com.upwardforge.helpdesk.ticket;

/** Thrown when no ticket has the requested id. Returned as HTTP 404. */
public class TicketNotFoundException extends RuntimeException {

    public TicketNotFoundException(long id) {
        super("No ticket with id " + id);
    }
}
