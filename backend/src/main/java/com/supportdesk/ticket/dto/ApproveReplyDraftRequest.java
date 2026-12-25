package com.supportdesk.ticket.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * The agent's final reply text when approving a draft (usually the AI draft, possibly edited).
 */
public record ApproveReplyDraftRequest(
        @NotBlank(message = "body is required")
        @Size(max = 5000, message = "body must be at most 5000 characters")
        String body
) {
}
