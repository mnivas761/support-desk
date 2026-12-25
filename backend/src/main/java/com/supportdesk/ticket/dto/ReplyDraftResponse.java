package com.supportdesk.ticket.dto;

import com.supportdesk.ticket.ReplyDraftStatus;

import java.time.Instant;
import java.util.UUID;

/**
 * AI reply draft returned only to agents. It is not a customer-visible comment.
 */
public record ReplyDraftResponse(
        UUID id,
        UUID ticketId,
        String body,
        ReplyDraftStatus status,
        Instant createdAt
) {
}
