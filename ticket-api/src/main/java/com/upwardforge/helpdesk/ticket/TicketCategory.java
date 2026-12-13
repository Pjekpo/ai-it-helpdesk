package com.upwardforge.helpdesk.ticket;

/**
 * What the ticket is about. A new ticket has no category until it has been triaged.
 */
public enum TicketCategory {
    /** Password resets, MFA resets, locked accounts. */
    ACCOUNT_ACCESS,
    /** Outlook and mailbox problems. */
    EMAIL,
    /** VPN, Wi-Fi and other connectivity problems. */
    NETWORK_VPN,
    PRINTING,
    HARDWARE,
    SOFTWARE,
    OTHER
}
