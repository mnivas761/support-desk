package com.supportdesk.ai;

import com.supportdesk.ticket.Sentiment;
import com.supportdesk.ticket.TicketCategory;
import com.supportdesk.ticket.TicketPriority;

/**
 * Validated ticket classification: an AI suggestion mapped onto the domain enums.
 */
public record TicketClassification(
        TicketCategory category,
        TicketPriority priority,
        Sentiment sentiment
) {
}
