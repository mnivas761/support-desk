package com.supportdesk.ticket.dto;

import java.time.Instant;
import java.util.UUID;

public record CommentResponse(
        UUID id,
        UUID authorId,
        String authorName,
        String body,
        Instant createdAt
) {
}
