package com.supportdesk.ticket.dto;

import com.supportdesk.ticket.TicketStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateTicketStatusRequest(
        @NotNull(message = "status is required")
        TicketStatus status
) {
}
