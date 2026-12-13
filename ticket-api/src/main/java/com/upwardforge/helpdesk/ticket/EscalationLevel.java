package com.upwardforge.helpdesk.ticket;

/**
 * Who is handling the ticket. Every ticket starts at L1 and can be escalated one level at a time.
 */
public enum EscalationLevel {

    /** Service desk: first-line fixes from the knowledge base. */
    L1,
    /** IT admin: changes that need the Microsoft 365 admin centre. */
    L2,
    /** Vendor or specialist support. */
    L3;

    public boolean isHighest() {
        return this == L3;
    }

    public EscalationLevel next() {
        if (isHighest()) {
            throw new IllegalStateException("L3 is the highest escalation level");
        }
        return values()[ordinal() + 1];
    }
}
