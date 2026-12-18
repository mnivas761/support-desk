package com.supportdesk.ticket.dto;

import com.supportdesk.ticket.TicketStatus;

import java.time.Instant;
import java.util.UUID;

public record TicketSummaryResponse(
        UUID id,
        UUID customerId,
        String customerName,
        String subject,
        TicketStatus status,
        Instant createdAt,
        Instant updatedAt
) {
}
