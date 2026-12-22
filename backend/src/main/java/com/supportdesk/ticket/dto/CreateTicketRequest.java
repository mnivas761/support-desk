package com.supportdesk.ticket.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Customer identity comes from the authenticated session, never from the request body.
 */
public record CreateTicketRequest(
        @NotBlank(message = "subject is required")
        @Size(max = 200, message = "subject must be at most 200 characters")
        String subject,

        @NotBlank(message = "description is required")
        @Size(max = 5000, message = "description must be at most 5000 characters")
        String description
) {
}
