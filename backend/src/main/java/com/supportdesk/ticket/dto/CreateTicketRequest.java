package com.supportdesk.ticket.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record CreateTicketRequest(
        @NotNull(message = "customerId is required")
        UUID customerId,

        @NotBlank(message = "subject is required")
        @Size(max = 200, message = "subject must be at most 200 characters")
        String subject,

        @NotBlank(message = "description is required")
        @Size(max = 5000, message = "description must be at most 5000 characters")
        String description
) {
}
