package com.supportdesk.ticket.dto;

import com.supportdesk.ticket.Sentiment;
import com.supportdesk.ticket.TicketCategory;
import com.supportdesk.ticket.TicketPriority;
import com.supportdesk.ticket.TicketStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record TicketDetailResponse(
        UUID id,
        UUID customerId,
        String customerName,
        String subject,
        String description,
        TicketStatus status,
        TicketCategory category,
        TicketPriority priority,
        Sentiment sentiment,
        Instant createdAt,
        Instant updatedAt,
        List<CommentResponse> comments
) {
}
