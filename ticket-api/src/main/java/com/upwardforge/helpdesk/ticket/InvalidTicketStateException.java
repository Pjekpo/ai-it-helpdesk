package com.upwardforge.helpdesk.ticket;

/** Thrown when an action is not allowed for the ticket's current state. Returned as HTTP 409. */
public class InvalidTicketStateException extends RuntimeException {

    public InvalidTicketStateException(String message) {
        super(message);
    }
}
