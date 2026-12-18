package com.supportdesk.common;

import com.supportdesk.ticket.TicketStatus;

public class InvalidTicketStatusTransitionException extends RuntimeException {

    public InvalidTicketStatusTransitionException(TicketStatus from, TicketStatus to) {
        super("Cannot change ticket status from " + from + " to " + to);
    }
}
