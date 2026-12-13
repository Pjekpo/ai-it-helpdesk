package com.upwardforge.helpdesk.ticket;

/** Who set the ticket's category, priority and suggested fix. */
public enum TriageSource {
    /** A person, through the triage endpoint. */
    MANUAL,
    /** The AI triage, from the knowledge base. */
    AI
}
