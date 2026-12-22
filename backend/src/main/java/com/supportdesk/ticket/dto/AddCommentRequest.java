package com.supportdesk.ticket.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AddCommentRequest(
        @NotBlank(message = "body is required")
        @Size(max = 5000, message = "body must be at most 5000 characters")
        String body
) {
}
