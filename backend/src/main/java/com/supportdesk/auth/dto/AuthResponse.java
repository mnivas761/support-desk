package com.supportdesk.auth.dto;

import com.supportdesk.user.Role;

import java.util.UUID;

public record AuthResponse(
        UUID id,
        String email,
        String fullName,
        Role role
) {
}
